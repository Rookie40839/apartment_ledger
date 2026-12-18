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
 * the same bills cannot end up waiting for each other.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmittedPaymentService {

    public static final String SUBMITTED = "SUBMITTED";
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

        PaymentSubmission submission = new PaymentSubmission();
        submission.setSocietyId(societyId);
        submission.setFlatId(flatId);
        submission.setUtr(r.utr().trim());
        submission.setUtrNormalized(utr);
        submission.setPaymentMethod(r.paymentMethod());
        submission.setPaymentDate(r.paymentDate());
        submission.setTotalPaise(total);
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

    private static void checkDate(LocalDate date, Bill bill) {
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
                s.getSubmittedAt(), s.getNote(), allocations, enteredBy, null);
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
        Map<UUID, Bill> bills = billRepository.findAllById(parts(submission).stream().map(Payment::getBillId).toList())
                .stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
        return ConfirmPreviewDto.of(submission.getPaymentDate(), parts(submission).stream()
                .map(p -> paymentService.previewPart(bills.get(p.getBillId()), p.getAmountPaise(), p.getPaymentDate()))
                .sorted(Comparator.comparing(ConfirmPreviewDto.PreviewPart::billingMonth)
                        .thenComparing(ConfirmPreviewDto.PreviewPart::billId)).toList());
    }

    /**
     * The money is in the bank: apply each part like an offline payment, or none of them. Every bill is
     * checked again under its lock, because it may have been paid or voided since.
     *
     * @param expectedLateFeeRemovedPaise what the preview showed; needed when late fees would be removed
     */
    @Auditable(module = "ACCOUNTING", action = "CONFIRM_SUBMITTED_PAYMENT")
    @Transactional
    public void confirm(UUID societyId, UUID submissionId, UUID reviewerId, Long expectedLateFeeRemovedPaise) {
        PaymentSubmission submission = lockSubmitted(societyId, submissionId);
        List<Payment> payments = parts(submission);
        List<Bill> bills = new ArrayList<>();
        for (Payment payment : payments) {
            Bill bill = lockBill(payment.getBillId());
            if (!isPayable(bill)) {
                throw new BadRequestException("Bill is not payable (" + name(bill) + ", status: " + bill.getStatus()
                        + "). Nothing was confirmed. Reject this payment instead.");
            }
            long outstanding = bill.outstandingPaise();
            if (payment.getAmountPaise() > outstanding) {
                throw new BadRequestException("This payment puts Rs. " + rupees(payment.getAmountPaise()) + " on "
                        + name(bill) + ", more than the bill still owes (Rs. " + rupees(outstanding)
                        + "). Nothing was confirmed. Reject this payment instead.");
            }
            bills.add(bill);
        }
        long[] feesRemoved = new long[payments.size()];
        for (int i = 0; i < payments.size(); i++) {
            feesRemoved[i] = lateFeeService.feesRemovedBy(bills.get(i), payments.get(i).getAmountPaise(), payments.get(i).getPaymentDate());
        }
        LateFeeService.requireSeen(java.util.Arrays.stream(feesRemoved).sum(), expectedLateFeeRemovedPaise);
        ZonedDateTime now = ZonedDateTime.now();
        review(submission, "CONFIRMED", null, reviewerId, now);
        for (int i = 0; i < payments.size(); i++) {
            Payment payment = payments.get(i);
            payment.setStatus("CONFIRMED");
            payment.setReviewedBy(reviewerId);
            payment.setReviewedAt(now);
            payment.setRecordedBy(reviewerId);
            // PaymentReceivedEvent tells the resident, with the receipt for this bill.
            Bill bill = bills.get(i);
            if (feesRemoved[i] > 0) {
                lateFeeService.removeFeesChargedAfter(bill, payment.getPaymentDate(), reviewerId);
            }
            if (payment.getAmountPaise() == bill.outstandingPaise()) {
                lateFeeService.settleSkipped(bill, payment.getPaymentDate());
            }
            paymentService.applyOfflinePayment(bill, payment, reviewerId);
        }
    }

    /** The money did not arrive: FAILED with a note the resident sees. Nothing reaches the ledger. */
    @Auditable(module = "ACCOUNTING", action = "REJECT_SUBMITTED_PAYMENT")
    @Transactional
    public void reject(UUID societyId, UUID submissionId, String note, UUID reviewerId) {
        String reason = note == null ? "" : note.trim();
        if (reason.isEmpty()) throw new BadRequestException("A note is required to reject a payment");
        if (reason.length() > MAX_NOTE) {
            throw new BadRequestException("The note must be at most " + MAX_NOTE + " characters");
        }
        PaymentSubmission submission = lockSubmitted(societyId, submissionId);
        ZonedDateTime now = ZonedDateTime.now();
        review(submission, "FAILED", reason, reviewerId, now);
        List<Payment> payments = parts(submission);
        for (Payment payment : payments) {
            payment.setStatus("FAILED");
            payment.setReviewNote(reason);
            payment.setReviewedBy(reviewerId);
            payment.setReviewedAt(now);
            paymentRepository.save(payment);
        }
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
