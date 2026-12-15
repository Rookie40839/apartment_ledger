package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.SubmitPaymentRequest;
import com.apartmentledger.accounting.dto.SubmittedPaymentDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
 * B2: a resident pays the society's own UPI ID or bank account and submits the UTR. The payment
 * waits as SUBMITTED, with nothing on the bill or the ledger, until the committee confirms it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubmittedPaymentService {

    public static final String SUBMITTED = "SUBMITTED";
    static final int MAX_PENDING_PER_BILL = 3;
    static final int MAX_NOTE = 500;
    /** A resident may have paid a little before the bill's month began. */
    static final int MAX_DAYS_BEFORE_PERIOD = 31;
    static final String DUPLICATE_UTR = "This UTR was already submitted";
    private static final Set<String> METHODS = Set.of("UPI", "NEFT", "BANK_TRANSFER", "CHEQUE");
    private static final Set<String> NOT_PAYABLE = Set.of("PAID", "VOID", "CANCELLED");
    private static final Pattern UTR = Pattern.compile("^[A-Z0-9]{6,30}$");
    private static final List<String> CONFIRMER_ROLES = List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT");

    private final PaymentRepository paymentRepository;
    private final BillRepository billRepository;
    private final ResidentRepository residentRepository;
    private final AdminRepository adminRepository;
    private final PaymentDetailsService paymentDetailsService;
    private final PaymentService paymentService;
    private final NotificationService notificationService;

    /** Spaces removed and uppercased, so one UTR typed two ways is still one UTR. Null when blank. */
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

    @Auditable(module = "ACCOUNTING", action = "SUBMIT_PAYMENT")
    @Transactional
    public Payment submit(UUID societyId, UUID flatId, UUID residentId, SubmitPaymentRequest r) {
        if (flatId == null) throw new BadRequestException("No flat associated with resident");
        if (r.billId() == null) throw new BadRequestException("billId is required");
        // Row lock: submissions and payments for one bill are checked one at a time (count and sum).
        Bill bill = billRepository.findByIdForUpdate(r.billId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        if (!bill.getSocietyId().equals(societyId) || !bill.getFlatId().equals(flatId)) {
            throw new ForbiddenException("Bill does not belong to your flat");
        }
        if (!paymentDetailsService.canReceivePayments(societyId)) {
            throw new BadRequestException("Your society has not added payment details yet");
        }
        if (!isPayable(bill)) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }
        if (r.paymentMethod() == null || !METHODS.contains(r.paymentMethod())) {
            throw new BadRequestException("Payment method must be UPI, NEFT, BANK_TRANSFER or CHEQUE");
        }
        String utr = normalizeUtr(r.utr());
        if (utr == null || !UTR.matcher(utr).matches()) {
            throw new BadRequestException("The UTR must be 6 to 30 letters and digits");
        }
        checkDate(r.paymentDate(), bill);
        String note = r.note() == null || r.note().isBlank() ? null : r.note().trim();
        if (note != null && note.length() > MAX_NOTE) {
            throw new BadRequestException("The note must be at most " + MAX_NOTE + " characters");
        }
        if (paymentRepository.utrAlreadyUsed(societyId, utr)) {
            throw new ConflictException(DUPLICATE_UTR);
        }
        if (paymentRepository.countByBillIdAndStatus(bill.getId(), SUBMITTED) >= MAX_PENDING_PER_BILL) {
            throw new BadRequestException("This bill already has " + MAX_PENDING_PER_BILL
                    + " payments waiting for confirmation");
        }
        long payable = Math.max(0L, bill.getTotalPaise() - bill.getAmountPaidPaise()
                - paymentRepository.sumAmountByBillIdAndStatus(bill.getId(), SUBMITTED));
        if (r.amountPaise() == null || r.amountPaise() <= 0 || r.amountPaise() > payable) {
            throw new BadRequestException("The amount must be more than 0 and at most Rs. " + rupees(payable)
                    + " (what the bill owes, less payments waiting for confirmation)");
        }

        Payment payment = new Payment();
        payment.setSocietyId(societyId);
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(r.amountPaise());
        payment.setPaymentMethod(r.paymentMethod());
        payment.setPaymentDate(r.paymentDate());
        payment.setReferenceId(r.utr().trim());
        payment.setUtrNormalized(utr);
        payment.setNotes(note);
        payment.setStatus(SUBMITTED);
        payment.setSubmittedBy(residentId);
        payment.setSubmittedAt(ZonedDateTime.now());
        Payment saved = saveUnlessUtrTaken(payment);

        String body = bill.getAptCode() + " submitted Rs. " + rupees(saved.getAmountPaise()) + ", UTR "
                + saved.getReferenceId() + ". Check it against the bank statement.";
        for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", CONFIRMER_ROLES)) {
            notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "PAYMENT_SUBMITTED",
                    "Payment to confirm", body, "/admin/accounting/payments/submitted", null);
        }
        return saved;
    }

    private static void checkDate(LocalDate date, Bill bill) {
        if (date == null) throw new BadRequestException("Payment date is required");
        if (date.isAfter(AppTime.today())) throw new BadRequestException("Payment date cannot be in the future");
        LocalDate earliest = bill.getBillingMonth().withDayOfMonth(1).minusDays(MAX_DAYS_BEFORE_PERIOD);
        if (date.isBefore(earliest)) {
            throw new BadRequestException("Payment date cannot be before " + earliest + " for this bill");
        }
    }

    /** Two flats can send the same UTR at once; the unique index stops the second. */
    private Payment saveUnlessUtrTaken(Payment payment) {
        try {
            return paymentRepository.saveAndFlush(payment);
        } catch (DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("payments_society_utr_key")) {
                throw new ConflictException(DUPLICATE_UTR);
            }
            throw e;
        }
    }

    /** Waiting for the committee, oldest first. */
    @Transactional(readOnly = true)
    public List<SubmittedPaymentDto> list(UUID societyId) {
        List<Payment> payments = paymentRepository.findBySocietyIdAndStatusOrderBySubmittedAtAsc(societyId, SUBMITTED);
        Map<UUID, Bill> bills = billRepository.findAllById(payments.stream().map(Payment::getBillId).distinct().toList())
                .stream().collect(Collectors.toMap(Bill::getId, Function.identity()));
        Map<UUID, String> names = residentRepository
                .findAllById(payments.stream().map(Payment::getSubmittedBy).distinct().toList())
                .stream().collect(Collectors.toMap(Resident::getId, Resident::getFullName));
        return payments.stream().map(p -> {
            Bill bill = bills.get(p.getBillId());
            return new SubmittedPaymentDto(p.getId(), p.getBillId(), p.getFlatId(), p.getAptCode(),
                    names.get(p.getSubmittedBy()), bill.getBillingMonth(), bill.getBillType(), p.getAmountPaise(),
                    p.getPaymentMethod(), p.getReferenceId(), p.getPaymentDate(), p.getSubmittedAt(), p.getNotes());
        }).toList();
    }

    @Transactional(readOnly = true)
    public boolean isSubmitted(UUID societyId, UUID paymentId) {
        return paymentRepository.findById(paymentId)
                .filter(p -> p.getSocietyId().equals(societyId) && SUBMITTED.equals(p.getStatus())).isPresent();
    }

    /** The money is in the bank: apply it like an offline payment. The bill is re-checked under its lock. */
    @Auditable(module = "ACCOUNTING", action = "CONFIRM_SUBMITTED_PAYMENT")
    @Transactional
    public Payment confirm(UUID societyId, UUID paymentId, UUID reviewerId) {
        Payment payment = lockSubmitted(societyId, paymentId);
        Bill bill = billRepository.findByIdForUpdate(payment.getBillId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        if (!isPayable(bill)) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus()
                    + "). Reject this payment instead.");
        }
        long outstanding = bill.getTotalPaise() - bill.getAmountPaidPaise();
        if (payment.getAmountPaise() > outstanding) {
            throw new BadRequestException("This payment of Rs. " + rupees(payment.getAmountPaise())
                    + " is more than the bill still owes (Rs. " + rupees(outstanding) + "). Reject this payment instead.");
        }
        payment.setStatus("CONFIRMED");
        payment.setReviewedBy(reviewerId);
        payment.setReviewedAt(ZonedDateTime.now());
        payment.setRecordedBy(reviewerId);
        // PaymentReceivedEvent tells the resident, with the receipt.
        return paymentService.applyOfflinePayment(bill, payment, reviewerId);
    }

    /** The money did not arrive: FAILED with a note the resident sees. Nothing reaches the ledger. */
    @Auditable(module = "ACCOUNTING", action = "REJECT_SUBMITTED_PAYMENT")
    @Transactional
    public Payment reject(UUID societyId, UUID paymentId, String note, UUID reviewerId) {
        String reason = note == null ? "" : note.trim();
        if (reason.isEmpty()) throw new BadRequestException("A note is required to reject a payment");
        if (reason.length() > MAX_NOTE) {
            throw new BadRequestException("The note must be at most " + MAX_NOTE + " characters");
        }
        Payment payment = lockSubmitted(societyId, paymentId);
        payment.setStatus("FAILED");
        payment.setReviewNote(reason);
        payment.setReviewedBy(reviewerId);
        payment.setReviewedAt(ZonedDateTime.now());
        Payment saved = paymentRepository.save(payment);
        String body = "Your payment of Rs. " + rupees(saved.getAmountPaise()) + " (UTR " + saved.getReferenceId()
                + ") was rejected: " + reason;
        residentRepository.findById(saved.getSubmittedBy()).filter(x -> "ACTIVE".equals(x.getStatus()))
                .ifPresent(x -> notificationService.sendNotification(societyId, x.getId(), "RESIDENT",
                        "PAYMENT_REJECTED", "Payment not confirmed", body,
                        "/resident/dues/bill/" + saved.getBillId(), x.getEmail()));
        log.info("Submitted payment {} rejected by {}", paymentId, reviewerId);
        return saved;
    }

    private Payment lockSubmitted(UUID societyId, UUID paymentId) {
        Payment payment = paymentRepository.findByIdForUpdate(paymentId)
                .filter(p -> p.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!SUBMITTED.equals(payment.getStatus())) {
            throw new ConflictException("Payment is already " + payment.getStatus() + ", not waiting for confirmation");
        }
        return payment;
    }
}
