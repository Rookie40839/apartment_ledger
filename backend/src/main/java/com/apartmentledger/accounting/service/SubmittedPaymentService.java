package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ConfirmPreviewDto;
import com.apartmentledger.accounting.dto.PaymentActor;
import com.apartmentledger.accounting.dto.SubmitPaymentRequest;
import com.apartmentledger.accounting.dto.SubmittedPaymentDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentSubmission;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.accounting.repository.PaymentSubmissionRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.NotificationService;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * B2: a resident pays the society's own UPI ID or bank account and submits the UTR. It waits as
 * SUBMITTED, with nothing on the bill or the ledger, until the committee confirms it.
 *
 * <p>V2: one transfer may pay several bills of the flat. It is one {@link PaymentSubmission} with one
 * {@link Payment} per bill, submitted, confirmed and rejected together.
 *
 * <p>Locks: the submission first, then its bills in ascending id order, so two requests that touch
 * the same bills cannot end up waiting for each other. Confirm also locks the flat's other open bills, in the
 * same ascending order, because credit it creates pays them (L2).
 *
 * <p>L2: money the society received is never refused at confirm. A part larger than its bill now owes pays the
 * bill and the rest becomes credit; a part whose bill was paid or voided meanwhile becomes credit whole
 * (status CREDITED); the submission's extra becomes credit. The confirmer must have seen that amount.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmittedPaymentService {

    public static final String SUBMITTED = "SUBMITTED";
    /** L2: a part whose bill could take none of it; the whole part went to the flat's credit. */
    public static final String CREDITED = "CREDITED";
    static final String CREDIT_REFERENCE = "PAYMENT_SUBMISSION";
    /** A submission in one of these holds its UTR. A rejected one gives it back. */
    static final List<String> ACTIVE = List.of(SUBMITTED, "CONFIRMED");
    static final int MAX_PENDING_PER_BILL = 3;
    static final int MAX_BILLS = 12;
    static final int MAX_NOTE = 500;
    /** A resident may have paid a little before the bill's month began. */
    static final int MAX_DAYS_BEFORE_PERIOD = 180;
    static final String DUPLICATE_UTR = "This UTR was already submitted";
    private static final Set<String> METHODS = Set.of("UPI", "NEFT", "BANK_TRANSFER", "CHEQUE");
    private static final Set<String> NOT_PAYABLE = Set.of("PAID", "VOID", "CANCELLED", "WRITTEN_OFF");
    private static final Set<String> BANK_METHODS = Set.of("UPI", "NEFT", "BANK_TRANSFER", "CHEQUE");
    private static final Pattern UTR = Pattern.compile("^[A-Z0-9]{6,30}$");
    private static final List<String> CONFIRMER_ROLES = List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT");
    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final PaymentSubmissionRepository submissionRepository;
    private final PaymentAuditTrail auditTrail;
    private final LateFeeService lateFeeService;
    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;
    private final ResidentRepository residentRepository;
    private final AdminRepository adminRepository;
    private final PaymentDetailsService paymentDetailsService;
    private final PaymentService paymentService;
    private final NotificationService notificationService;
    private final AdvanceService advanceService;

    /** Spaces removed and uppercased, so one UTR typed two ways is still one UTR. Null when blank. */
    /** The UTR behind a reference the committee typed: null for cash, or when it does not look like one. */
    static String offlineUtr(String method, String reference) {
        String utr = normalizeUtr(reference);
        return utr != null && BANK_METHODS.contains(method) && UTR.matcher(utr).matches() ? utr : null;
    }

    static String normalizeUtr(String utr) {
        if (utr == null) return null;
        String s = utr.replaceAll("\\s", "").toUpperCase(Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    static boolean isPayable(Bill bill) {
        return !NOT_PAYABLE.contains(bill.getStatus());
    }

    static String rupees(long paise) {
        return String.format(Locale.ROOT, "%d.%02d", paise / 100, paise % 100);
    }

    /** How an error names one bill of several. */
    private static String name(Bill bill) {
        return "the " + MONTH.format(bill.getBillingMonth()) + " bill of " + bill.getAptCode();
    }

    @Auditable(module = "ACCOUNTING", action = "SUBMIT_PAYMENT")
    @Transactional
    public SubmittedPaymentDto submit(UUID societyId, UUID flatId, UUID residentId, SubmitPaymentRequest r) {
        if (flatId == null) throw new BadRequestException("No flat associated with resident");
        List<SubmitPaymentRequest.Allocation> requested = r.effectiveAllocations();
        if (requested.isEmpty() || requested.size() > MAX_BILLS) {
            throw new BadRequestException("One payment can cover 1 to " + MAX_BILLS + " bills");
        }
        if (requested.stream().anyMatch(a -> a == null || a.billId() == null)) {
            throw new BadRequestException("billId is required");
        }
        if (requested.stream().map(SubmitPaymentRequest.Allocation::billId).distinct().count() != requested.size()) {
            throw new BadRequestException("A bill can be listed only once");
        }
        List<SubmitPaymentRequest.Allocation> allocations = requested.stream()
                .sorted(Comparator.comparing(SubmitPaymentRequest.Allocation::billId)).toList();

        // Row locks: submissions and payments for one bill are checked one at a time (count and sum).
        List<Bill> bills = new ArrayList<>();
        for (SubmitPaymentRequest.Allocation a : allocations) {
            Bill bill = lockBill(a.billId());
            if (!bill.getSocietyId().equals(societyId) || !bill.getFlatId().equals(flatId)) {
                throw new ForbiddenException("Bill does not belong to your flat");
            }
            bills.add(bill);
        }
        if (!paymentDetailsService.canReceivePayments(societyId)) {
            throw new BadRequestException("Your society has not added payment details yet");
        }
        if (r.paymentMethod() == null || !METHODS.contains(r.paymentMethod())) {
            throw new BadRequestException("Payment method must be UPI, NEFT, BANK_TRANSFER or CHEQUE");
        }
        String utr = normalizeUtr(r.utr());
        if (utr == null || !UTR.matcher(utr).matches()) {
            throw new BadRequestException("The UTR must be 6 to 30 letters and digits");
        }
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (note != null && note.length() > MAX_NOTE) {
            throw new BadRequestException("The note must be at most " + MAX_NOTE + " characters");
        }
        // Covers both kinds: a payment of an active submission, and one the committee recorded.
        if (paymentRepository.utrAlreadyUsed(societyId, utr)) {
            throw new ConflictException(DUPLICATE_UTR);
        }
        long total = 0;
        for (int i = 0; i < bills.size(); i++) {
            checkAllocation(bills.get(i), allocations.get(i).amountPaise(), r.paymentDate());
            total = Math.addExact(total, allocations.get(i).amountPaise());
        }
        long extra = r.extra();
        if (extra < 0) throw new BadRequestException("The extra amount cannot be negative");
        total = Math.addExact(total, extra);

        PaymentSubmission submission = new PaymentSubmission();
        submission.setSocietyId(societyId);
        submission.setFlatId(flatId);
        submission.setUtr(r.utr().trim());
        submission.setUtrNormalized(utr);
        submission.setPaymentMethod(r.paymentMethod());
        submission.setPaymentDate(r.paymentDate());
        submission.setTotalPaise(total);
        submission.setExtraPaise(extra);
        submission.setStatus(SUBMITTED);
        submission.setNote(note);
        submission.setSubmittedBy(residentId);
        submission.setSubmittedAt(ZonedDateTime.now());
        submission = saveUnlessUtrTaken(submission);

        List<Payment> payments = new ArrayList<>();
        for (int i = 0; i < bills.size(); i++) {
            payments.add(paymentRepository.save(part(submission, bills.get(i), allocations.get(i).amountPaise())));
        }

        SubmittedPaymentDto dto = toDto(submission, payments,
                bills.stream().collect(Collectors.toMap(Bill::getId, Function.identity())), null);
        String body = dto.aptCode() + " submitted Rs. " + rupees(total)
                + (bills.size() == 1 ? "" : " for " + bills.size() + " bills")
                + (extra > 0 ? " (Rs. " + rupees(extra) + " of it extra, to keep as credit)" : "")
                + ", UTR " + submission.getUtr() + ". Check it against the bank statement.";
        for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", CONFIRMER_ROLES)) {
            notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "PAYMENT_SUBMITTED",
                    "Payment to confirm", body, "/admin/accounting/payments/submitted", null);
        }
        return dto;
    }

    private void checkAllocation(Bill bill, Long amountPaise, LocalDate date) {
        if (!isPayable(bill)) {
            throw new BadRequestException("Bill is not payable (" + name(bill) + ", status: " + bill.getStatus() + ")");
        }
        checkDate(date, bill);
        if (paymentRepository.countByBillIdAndStatus(bill.getId(), SUBMITTED) >= MAX_PENDING_PER_BILL) {
            throw new BadRequestException("There are already " + MAX_PENDING_PER_BILL
                    + " payments waiting for confirmation on " + name(bill));
        }
        long payable = Math.max(0L, bill.outstandingPaise()
                - paymentRepository.sumAmountByBillIdAndStatus(bill.getId(), SUBMITTED));
        if (amountPaise == null || amountPaise <= 0 || amountPaise > payable) {
            throw new BadRequestException("The amount for " + name(bill) + " must be more than 0 and at most Rs. "
                    + rupees(payable) + " (what the bill owes, less payments waiting for confirmation)");
        }
    }

    /** The same rule for a UTR a resident sends and a payment the committee records. */
    static void checkDate(LocalDate date, Bill bill) {
        if (date == null) throw new BadRequestException("Payment date is required");
        if (date.isAfter(AppTime.today())) throw new BadRequestException("Payment date cannot be in the future");
        LocalDate earliest = bill.getBillingMonth().withDayOfMonth(1).minusDays(MAX_DAYS_BEFORE_PERIOD);
        if (date.isBefore(earliest)) {
            throw new BadRequestException("Payment date cannot be more than " + MAX_DAYS_BEFORE_PERIOD
                    + " days before the month of " + name(bill) + " (" + earliest + " or later)");
        }
    }

    private static Payment part(PaymentSubmission s, Bill bill, long amountPaise) {
        Payment payment = new Payment();
        payment.setSubmissionId(s.getId());
        payment.setSocietyId(s.getSocietyId());
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(amountPaise);
        payment.setPaymentMethod(s.getPaymentMethod());
        payment.setPaymentDate(s.getPaymentDate());
        payment.setReferenceId(s.getUtr());
        payment.setUtrNormalized(s.getUtrNormalized());
        payment.setNotes(s.getNote());
        payment.setStatus(SUBMITTED);
        payment.setSubmittedBy(s.getSubmittedBy());
        payment.setSubmittedAt(s.getSubmittedAt());
        return payment;
    }

    /** Two flats can send the same UTR at once; the unique index stops the second. */
    private PaymentSubmission saveUnlessUtrTaken(PaymentSubmission submission) {
        try {
            return submissionRepository.saveAndFlush(submission);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("payment_submissions_society_utr_key")) {
                throw new ConflictException(DUPLICATE_UTR);
            }
            throw e;
        }
    }

    /** Waiting for the committee, oldest first. */
    @Transactional(readOnly = true)
    public List<SubmittedPaymentDto> list(UUID societyId) {
        List<PaymentSubmission> submissions =
                submissionRepository.findBySocietyIdAndStatusOrderBySubmittedAtAsc(societyId, SUBMITTED);
        List<Payment> payments = paymentRepository
                .findBySubmissionIdIn(submissions.stream().map(PaymentSubmission::getId).toList());
        Map<UUID, List<Payment>> parts = payments.stream().collect(Collectors.groupingBy(Payment::getSubmissionId));
        Map<UUID, Bill> bills = billRepository
                .findAllById(payments.stream().map(Payment::getBillId).distinct().toList())
                .stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
        PaymentAuditTrail.Trail trail = auditTrail.of(payments);
        return submissions.stream().map(s -> {
            List<Payment> own = parts.get(s.getId());
            return toDto(s, own, bills, trail.enteredBy(own.get(0)));
        }).toList();
    }

    /** Bills by month, oldest first, as a person would list them. */
    private static SubmittedPaymentDto toDto(PaymentSubmission s, List<Payment> parts, Map<UUID, Bill> bills,
                                             PaymentActor enteredBy) {
        List<SubmittedPaymentDto.BillShare> allocations = parts.stream().map(p -> {
            Bill bill = bills.get(p.getBillId());
            return new SubmittedPaymentDto.BillShare(p.getId(), p.getBillId(), p.getAptCode(), bill.getBillingMonth(),
                    bill.getBillType(), p.getAmountPaise());
        }).sorted(Comparator.comparing(SubmittedPaymentDto.BillShare::billingMonth)
                .thenComparing(SubmittedPaymentDto.BillShare::billId)).toList();
        SubmittedPaymentDto.BillShare first = allocations.get(0);
        return new SubmittedPaymentDto(s.getId(), s.getStatus(), first.billId(), s.getFlatId(), first.aptCode(),
                enteredBy == null ? null : enteredBy.name(), s.getTotalPaise(), s.getPaymentMethod(), s.getUtr(), s.getPaymentDate(),
                s.getSubmittedAt(), s.getNote(), allocations, enteredBy, null, s.getExtraPaise());
    }

    /**
     * The submission {@code id} names: its own id, or the id of one of its payments, which is what app
     * builds from before split payments send. Empty when it is neither.
     */
    @Transactional(readOnly = true)
    public Optional<UUID> submissionId(UUID societyId, UUID id) {
        return submissionRepository.findById(id)
                .filter(s -> s.getSocietyId().equals(societyId)).map(PaymentSubmission::getId)
                .or(() -> paymentRepository.findById(id)
                        .filter(p -> p.getSocietyId().equals(societyId)).map(Payment::getSubmissionId));
    }

    /** What {@link #confirm} would do now. Nothing is locked or changed. */
    @Transactional(readOnly = true)
    public ConfirmPreviewDto preview(UUID societyId, UUID submissionId) {
        PaymentSubmission submission = requireSubmitted(submissionRepository.findById(submissionId), societyId);
        List<Payment> payments = parts(submission);
        Map<UUID, Bill> bills = billRepository.findAllById(payments.stream().map(Payment::getBillId).toList())
                .stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
        List<Split> splits = payments.stream().map(p -> split(bills.get(p.getBillId()), p)).toList();
        long credit = credit(submission, splits);
        List<LocalDate> pays = credit > 0 ? creditPays(submission, splits, credit) : List.of();
        return ConfirmPreviewDto.of(submission.getPaymentDate(), splits.stream().map(Split::preview)
                .sorted(Comparator.comparing(ConfirmPreviewDto.PreviewPart::billingMonth)
                        .thenComparing(ConfirmPreviewDto.PreviewPart::billId)).toList(),
                submission.getExtraPaise(), pays);
    }

    /** L2: what confirm does with one part: late fees it removes, a held-back one it adds, what goes to the bill, what becomes credit. */
    record Split(Bill bill, Payment part, long feesRemoved, long feeAdded, long applied, long toCredit) {
        ConfirmPreviewDto.PreviewPart preview() {
            return new ConfirmPreviewDto.PreviewPart(bill.getId(), bill.getBillingMonth(), part.getAmountPaise(),
                    bill.outstandingPaise(), feesRemoved, applied, toCredit, feeAdded);
        }
    }

    /**
     * Written off: refused, as before L2 (reverse the write-off first). Paid, voided or cancelled: all credit.
     * Otherwise the bill takes what it owes once fees charged after the payment date are gone.
     */
    private Split split(Bill bill, Payment part) {
        long amount = part.getAmountPaise();
        if ("WRITTEN_OFF".equals(bill.getStatus())) {
            throw new BadRequestException("Bill is written off (" + name(bill) + "). Nothing was confirmed. "
                    + "Reverse the write-off first, or reject this payment.");
        }
        if (!isPayable(bill)) return new Split(bill, part, 0L, 0L, 0L, amount);
        long fees = lateFeeService.feesRemovedByAtLeast(bill, amount, part.getPaymentDate());
        long owes = Math.max(0L, bill.outstandingPaise() - fees);
        if (amount > owes && bill.getWrittenOffPaise() > 0) {
            throw new BadRequestException("This payment puts Rs. " + rupees(amount) + " on " + name(bill)
                    + ", more than the bill still owes (Rs. " + rupees(owes) + "), and part of the bill is written off. "
                    + "Nothing was confirmed. Reverse the write-off first, or reject this payment.");
        }
        long applied = Math.min(amount, owes);
        // As confirm does: only a payment that settles the bill decides about a held-back fee.
        long added = fees == 0 && applied == owes ? lateFeeService.skippedFeeDue(bill, part.getPaymentDate()) : 0L;
        return new Split(bill, part, fees, added, applied, amount - applied);
    }

    private static long credit(PaymentSubmission submission, List<Split> splits) {
        return submission.getExtraPaise() + splits.stream().mapToLong(Split::toCredit).sum();
    }

    /** The months of the flat's open bills the credit will pay, oldest first, as {@link AdvanceService#applyToOpenBills} does. */
    private List<LocalDate> creditPays(PaymentSubmission submission, List<Split> splits, long credit) {
        Map<UUID, Split> own = splits.stream().collect(Collectors.toMap(s -> s.bill().getId(), Function.identity()));
        long available = Math.max(0L, advanceService.balance(submission.getSocietyId(), submission.getFlatId())) + credit;
        List<LocalDate> months = new ArrayList<>();
        for (UUID id : billRepository.findOpenBillIds(submission.getFlatId())) {
            if (available <= 0) break;
            Split split = own.get(id);
            if (split == null && paymentRepository.isWaiting(id)) continue;
            Bill bill = split != null ? split.bill() : billRepository.findById(id).orElse(null);
            if (bill == null) continue;
            long owes = bill.outstandingPaise() - (split == null ? 0L : split.feesRemoved() + split.applied() - split.feeAdded());
            if (owes <= 0) continue;
            available -= Math.min(owes, available);
            months.add(bill.getBillingMonth());
        }
        return months;
    }

    /** Nothing becomes credit unless the confirmer's screen showed that amount (L2), like late fees (L1). */
    static void requireCreditSeen(long creditPaise, Long expected) {
        LateFeeService.requireSeen(creditPaise, expected);
    }

    /**
     * The money is in the bank: apply each part like an offline payment, or none of them. Every bill is
     * checked again under its lock, because it may have been paid or voided since: what a bill can no longer
     * take becomes credit for the flat (L2), which then pays the flat's open bills, oldest first.
     *
     * @param expectedLateFeeRemovedPaise what the preview showed; needed when late fees would be removed
     * @param expectedCreditPaise what the preview showed; needed when credit would be created
     * @param expectedLateFeeAddedPaise what the preview showed; null from app versions that cannot show it
     */
    @Auditable(module = "ACCOUNTING", action = "CONFIRM_SUBMITTED_PAYMENT")
    @Transactional
    public void confirm(UUID societyId, UUID submissionId, UUID reviewerId, Long expectedLateFeeRemovedPaise,
                        Long expectedCreditPaise, Long expectedLateFeeAddedPaise) {
        PaymentSubmission submission = lockSubmitted(societyId, submissionId);
        List<Payment> payments = parts(submission);
        Map<UUID, Bill> locked = lockWithOpenBills(submission.getFlatId(), payments);
        List<Split> splits = payments.stream().map(p -> split(locked.get(p.getBillId()), p)).toList();
        LateFeeService.requireSeen(splits.stream().mapToLong(Split::feesRemoved).sum(), expectedLateFeeRemovedPaise);
        long credit = credit(submission, splits);
        requireCreditSeen(credit, expectedCreditPaise);
        if (expectedLateFeeAddedPaise != null) {
            LateFeeService.requireSeen(splits.stream().mapToLong(Split::feeAdded).sum(), expectedLateFeeAddedPaise);
        }

        ZonedDateTime now = ZonedDateTime.now();
        review(submission, "CONFIRMED", null, reviewerId, now);
        for (Split split : splits) {
            Payment payment = split.part();
            Bill bill = split.bill();
            payment.setReviewedBy(reviewerId);
            payment.setReviewedAt(now);
            payment.setRecordedBy(reviewerId);
            if (split.applied() == 0) {
                payment.setStatus(CREDITED);
                paymentRepository.save(payment);
                continue;
            }
            payment.setStatus("CONFIRMED");
            payment.setAmountPaise(split.applied());
            // PaymentReceivedEvent tells the resident, with the receipt for this bill.
            if (split.feesRemoved() > 0) {
                lateFeeService.removeFeesChargedAfter(bill, payment.getPaymentDate(), reviewerId);
            }
            if (payment.getAmountPaise() == bill.outstandingPaise()) {
                lateFeeService.settleSkipped(bill, payment.getPaymentDate());
            }
            paymentService.applyOfflinePayment(bill, payment, reviewerId);
        }
        if (credit > 0) {
            String aptCode = payments.get(0).getAptCode();
            advanceService.recordAdvance(societyId, submission.getFlatId(), aptCode, credit, CREDIT_REFERENCE,
                    submission.getId(), "Extra from UTR " + submission.getUtr(), reviewerId);
            paymentService.publishCreditHeld(societyId, submission.getFlatId(), aptCode, credit, submission.getUtr());
            advanceService.applyToOpenBills(societyId, submission.getFlatId(), reviewerId);
        }
    }

    /** The submission's bills and the flat's other open bills, locked in ascending id order. */
    private Map<UUID, Bill> lockWithOpenBills(UUID flatId, List<Payment> payments) {
        java.util.TreeSet<UUID> ids = new java.util.TreeSet<>(billRepository.findOpenBillIds(flatId));
        payments.forEach(p -> ids.add(p.getBillId()));
        Map<UUID, Bill> locked = new java.util.HashMap<>();
        for (UUID id : ids) locked.put(id, lockBill(id));
        return locked;
    }

    /** The money did not arrive: FAILED with a note the resident sees. The payment never reaches the ledger. */
    @Auditable(module = "ACCOUNTING", action = "REJECT_SUBMITTED_PAYMENT")
    @Transactional
    public void reject(UUID societyId, UUID submissionId, String note, UUID reviewerId) {
        String reason = note == null ? "" : note.trim();
        if (reason.isEmpty()) throw new BadRequestException("A note is required to reject a payment");
        if (reason.length() > MAX_NOTE) {
            throw new BadRequestException("The note must be at most " + MAX_NOTE + " characters");
        }
        PaymentSubmission submission = lockSubmitted(societyId, submissionId);
        List<Payment> payments = parts(submission);
        lockWithOpenBills(submission.getFlatId(), payments);
        ZonedDateTime now = ZonedDateTime.now();
        review(submission, "FAILED", reason, reviewerId, now);
        for (Payment payment : payments) {
            payment.setStatus("FAILED");
            payment.setReviewNote(reason);
            payment.setReviewedBy(reviewerId);
            payment.setReviewedAt(now);
            paymentRepository.save(payment);
        }
        // Credit skipped these bills while the payment waited.
        advanceService.applyToOpenBills(societyId, submission.getFlatId(), reviewerId);
        String body = "Your payment of Rs. " + rupees(submission.getTotalPaise()) + " (UTR " + submission.getUtr()
                + ") was rejected: " + reason;
        String link = payments.size() == 1 ? "/resident/dues/bill/" + payments.get(0).getBillId() : "/resident/dues";
        residentRepository.findById(submission.getSubmittedBy()).filter(x -> "ACTIVE".equals(x.getStatus()))
                .ifPresent(x -> notificationService.sendNotification(societyId, x.getId(), "RESIDENT",
                        "PAYMENT_REJECTED", "Payment not confirmed", body, link, x.getEmail()));
        log.info("Payment submission {} rejected by {}", submissionId, reviewerId);
    }

    private void review(PaymentSubmission submission, String status, String note, UUID reviewerId, ZonedDateTime at) {
        submission.setStatus(status);
        submission.setReviewNote(note);
        submission.setReviewedBy(reviewerId);
        submission.setReviewedAt(at);
        submissionRepository.save(submission);
    }

    /** In ascending bill id order: the order their bills are locked in. */
    private List<Payment> parts(PaymentSubmission submission) {
        return paymentRepository.findBySubmissionIdIn(List.of(submission.getId())).stream()
                .sorted(Comparator.comparing(Payment::getBillId)).toList();
    }

    private Bill lockBill(UUID billId) {
        return billRepository.findByIdForUpdate(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
    }

    private PaymentSubmission lockSubmitted(UUID societyId, UUID submissionId) {
        return requireSubmitted(submissionRepository.findByIdForUpdate(submissionId), societyId);
    }

    private static PaymentSubmission requireSubmitted(Optional<PaymentSubmission> found, UUID societyId) {
        PaymentSubmission submission = found
                .filter(s -> s.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!SUBMITTED.equals(submission.getStatus())) {
            throw new ConflictException("Payment is already " + submission.getStatus() + ", not waiting for confirmation");
        }
        return submission;
    }
}
