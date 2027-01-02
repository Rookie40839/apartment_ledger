package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.dto.ConfirmPreviewDto;
import com.apartmentledger.accounting.dto.RecordPaymentRequest;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.entity.PaymentOrder;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.apartmentledger.common.AppTime;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final com.apartmentledger.accounting.repository.PaymentSubmissionRepository submissionRepository;
    private final PaymentOrderRepository paymentOrderRepository;
    private final BillRepository billRepository;
    private final LedgerService ledgerService;
    private final LateFeeService lateFeeService;
    private final com.apartmentledger.auth.repository.ResidentRepository residentRepository;
    private final org.springframework.context.ApplicationEventPublisher eventPublisher;
    private final AdvanceService advanceService;
    private final NotificationService notificationService;
    private final AdminRepository adminRepository;

    private static final String UTR_RECORDED = "This UTR is already on another recorded payment. Do not record it again.";
    private static final List<String> REVIEWER_ROLES = List.of("SUPER_ADMIN", "ADMIN");
    /** What can be a duplicate of a new payment. A rejected (FAILED) one cannot: re-entering it is the fix. */
    private static final List<String> DUPLICATE_STATUSES = List.of("CONFIRMED", "FLAGGED", "SUBMITTED");

    @Auditable(module = "ACCOUNTING", action = "RECORD_OFFLINE_PAYMENT")
    @Transactional
    public Payment recordOfflinePayment(RecordPaymentRequest request, UUID adminId) {
        // Row lock: a concurrent payment on the same bill waits here, then sees the updated amount paid.
        Bill bill = billRepository.findByIdForUpdate(request.getBillId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));

        if (!bill.getSocietyId().equals(request.getSocietyId())) {
            throw new ForbiddenException("Bill does not belong to this society");
        }

        if (!SubmittedPaymentService.isPayable(bill)) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + ")");
        }

        long outstanding = bill.outstandingPaise();
        if (request.getAmountPaise() == null || request.getAmountPaise() <= 0 || request.getAmountPaise() > outstanding) {
            throw new BadRequestException("Payment amount must be > 0 and <= remaining outstanding (" + outstanding + ")");
        }

        SubmittedPaymentService.checkDate(request.getPaymentDate(), bill);

        String reference = request.getReferenceId() == null || request.getReferenceId().isBlank()
                ? null : request.getReferenceId().trim();
        if (reference != null && "CASH".equals(request.getPaymentMethod())) {
            throw new BadRequestException("A cash payment has no transaction ID. Leave it empty; a receipt number can go in the notes.");
        }

        String utr = SubmittedPaymentService.offlineUtr(request.getPaymentMethod(), reference);
        if (utr != null) {
            submissionRepository.findFirstBySocietyIdAndUtrNormalizedAndStatusIn(
                    request.getSocietyId(), utr, SubmittedPaymentService.ACTIVE).ifPresent(s -> {
                throw new ConflictException(SubmittedPaymentService.SUBMITTED.equals(s.getStatus())
                        ? "A resident already submitted this UTR. Confirm that submission instead of recording it again."
                        : "A resident submitted this UTR and it is already confirmed. Do not record it again.");
            });
            if (paymentRepository.utrAlreadyUsed(request.getSocietyId(), utr)) {
                throw new ConflictException(UTR_RECORDED);
            }
        }

        Payment payment = new Payment();
        payment.setSocietyId(request.getSocietyId());
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(request.getAmountPaise());
        payment.setPaymentMethod(request.getPaymentMethod());
        payment.setPaymentDate(request.getPaymentDate());
        payment.setReferenceId(reference);
        payment.setUtrNormalized(utr);
        payment.setNotes(request.getNotes());
        payment.setStatus("CONFIRMED");
        payment.setRecordedBy(adminId);

        // Duplicate Check
        ZonedDateTime fiveMinsAgo = ZonedDateTime.now().minusMinutes(5);
        if (paymentRepository.existsByBillIdAndAmountPaiseAndStatusInAndCreatedAtAfter(
                bill.getId(), request.getAmountPaise(), DUPLICATE_STATUSES, fiveMinsAgo)) {
            payment.setStatus("FLAGGED");
            payment.setNotes((payment.getNotes() != null ? payment.getNotes() + " " : "") + "[FLAGGED as possible duplicate]");
            saveUnlessUtrTaken(payment);
            log.warn("Flagged duplicate payment for Bill {} Amount {}", bill.getId(), request.getAmountPaise());
            return payment;
        }

        removeFeesChargedAfter(bill, payment, request.getExpectedLateFeeRemovedPaise(), adminId);
        // Recorded and confirmed in one step, by the same person.
        payment.setReviewedBy(adminId);
        payment.setReviewedAt(ZonedDateTime.now());
        if (utr != null) {
            saveUnlessUtrTaken(payment);
        }
        return applyOfflinePayment(bill, payment, adminId);
    }

    /** L1: a payment made before a late fee was charged does not owe it, once it pays the rest. Before the payment is applied. */
    private void removeFeesChargedAfter(Bill bill, Payment payment, Long expected, UUID actorId) {
        long fees = lateFeeService.feesRemovedBy(bill, payment.getAmountPaise(), payment.getPaymentDate());
        LateFeeService.requireSeen(fees, expected);
        if (fees > 0) {
            lateFeeService.removeFeesChargedAfter(bill, payment.getPaymentDate(), actorId);
        }
    }

    ConfirmPreviewDto.PreviewPart previewPart(Bill bill, long amountPaise, LocalDate paymentDate) {
        return new ConfirmPreviewDto.PreviewPart(bill.getId(), bill.getBillingMonth(), amountPaise, bill.outstandingPaise(),
                lateFeeService.feesRemovedBy(bill, amountPaise, paymentDate), amountPaise, 0L, 0L);
    }

    /** What {@link #recordOfflinePayment} would do to the bill's late fees. Nothing is changed. */
    @Transactional(readOnly = true)
    public ConfirmPreviewDto previewOffline(UUID societyId, UUID billId, long amountPaise, LocalDate paymentDate) {
        Bill bill = billRepository.findById(billId).filter(b -> b.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        return ConfirmPreviewDto.of(paymentDate, List.of(previewPart(bill, amountPaise, paymentDate)));
    }

    /** What {@link #confirmFlagged} would do. Nothing is locked or changed. */
    @Transactional(readOnly = true)
    public ConfirmPreviewDto previewFlagged(UUID societyId, UUID paymentId) {
        Payment payment = requireFlagged(paymentRepository.findById(paymentId), societyId);
        return previewOffline(societyId, payment.getBillId(), payment.getAmountPaise(), payment.getPaymentDate());
    }

    /** Two people recording one UTR at the same moment both pass the check above; the unique index stops the second. */
    private void saveUnlessUtrTaken(Payment payment) {
        try {
            paymentRepository.saveAndFlush(payment);
        } catch (org.springframework.dao.DataIntegrityViolationException e) {
            if (String.valueOf(e.getMostSpecificCause().getMessage()).contains("payments_society_utr_key")) {
                throw new ConflictException(UTR_RECORDED);
            }
            throw e;
        }
    }

    /** Offline payments the duplicate check held back, newest first. */
    @Transactional(readOnly = true)
    public List<Payment> listFlagged(UUID societyId) {
        return paymentRepository.findBySocietyIdAndStatusOrderByCreatedAtDesc(societyId, "FLAGGED");
    }

    /**
     * A reviewer says a FLAGGED payment is genuine: apply it exactly like a normal offline payment.
     * The bill is re-checked under its lock, since it may have been paid or voided since.
     */
    @com.apartmentledger.common.audit.Auditable(module = "ACCOUNTING", action = "CONFIRM_FLAGGED_PAYMENT")
    @Transactional
    public Payment confirmFlagged(UUID societyId, UUID paymentId, UUID reviewerId, Long expectedLateFeeRemovedPaise) {
        Payment payment = lockFlagged(societyId, paymentId);
        Bill bill = billRepository.findByIdForUpdate(payment.getBillId())
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        if (!SubmittedPaymentService.isPayable(bill)) {
            throw new BadRequestException("Bill is not payable (status: " + bill.getStatus() + "). Reject this payment instead.");
        }
        long outstanding = bill.outstandingPaise();
        if (payment.getAmountPaise() > outstanding) {
            throw new BadRequestException("Payment amount " + payment.getAmountPaise()
                    + " is more than the bill still owes (" + outstanding + "). Reject this payment instead.");
        }
        removeFeesChargedAfter(bill, payment, expectedLateFeeRemovedPaise, reviewerId);
        payment.setStatus("CONFIRMED");
        payment.setNotes(appendNote(payment.getNotes(), "[Confirmed after review]"));
        payment.setReviewedBy(reviewerId);
        payment.setReviewedAt(ZonedDateTime.now());
        return applyOfflinePayment(bill, payment, reviewerId);
    }

    /** A reviewer says a FLAGGED payment is a duplicate: mark it FAILED. Nothing reaches the ledger. */
    @com.apartmentledger.common.audit.Auditable(module = "ACCOUNTING", action = "REJECT_FLAGGED_PAYMENT")
    @Transactional
    public Payment rejectFlagged(UUID societyId, UUID paymentId, String note, UUID reviewerId) {
        if (note == null || note.isBlank()) {
            throw new BadRequestException("A note is required to reject a payment");
        }
        if (note.length() > 500) {
            throw new BadRequestException("The note must be at most 500 characters");
        }
        Payment payment = lockFlagged(societyId, paymentId);
        payment.setStatus("FAILED");
        payment.setNotes(appendNote(payment.getNotes(), "[Rejected after review: " + note.trim() + "]"));
        payment.setReviewNote(note.trim());
        payment.setReviewedBy(reviewerId);
        payment.setReviewedAt(ZonedDateTime.now());
        log.info("Flagged payment {} rejected by {}", paymentId, reviewerId);
        return paymentRepository.save(payment);
    }

    private Payment lockFlagged(UUID societyId, UUID paymentId) {
        return requireFlagged(paymentRepository.findByIdForUpdate(paymentId), societyId);
    }

    private static Payment requireFlagged(java.util.Optional<Payment> found, UUID societyId) {
        Payment payment = found
                .filter(p -> p.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found"));
        if (!"FLAGGED".equals(payment.getStatus())) {
            throw new ConflictException("Payment is " + payment.getStatus() + ", not awaiting review");
        }
        return payment;
    }

    private static String appendNote(String notes, String addition) {
        return notes == null || notes.isBlank() ? addition : notes + " " + addition;
    }

    /** Saves a CONFIRMED offline payment and applies it: bill amounts, Dr BANK / Cr AR, PaymentReceivedEvent. Caller holds the bill lock, in its transaction. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public Payment applyOfflinePayment(Bill bill, Payment payment, UUID adminId) {
        Payment savedPayment = paymentRepository.save(payment);

        // Update Bill Status
        long newPaidAmount = bill.getAmountPaidPaise() + savedPayment.getAmountPaise();
        bill.setAmountPaidPaise(newPaidAmount);
        
        if (bill.outstandingPaise() <= 0) {
            bill.setStatus("PAID");
        } else {
            bill.setStatus("PARTIALLY_PAID");
        }
        billRepository.save(bill);

        // Record the paired ledger entries for the payment: DEBIT bank (cash now
        // held) and CREDIT accounts receivable (clearing what the flat owed).
        ledgerService.recordEntry(
                savedPayment.getSocietyId(),
                savedPayment.getFlatId(),
                savedPayment.getAptCode(),
                "BANK",
                "DEBIT",
                savedPayment.getAmountPaise(),
                "Payment received via " + savedPayment.getPaymentMethod() + (savedPayment.getReferenceId() != null ? " Ref: " + savedPayment.getReferenceId() : ""),
                "PAYMENT",
                savedPayment.getId(),
                adminId
        );
        ledgerService.recordEntry(
                savedPayment.getSocietyId(),
                savedPayment.getFlatId(),
                savedPayment.getAptCode(),
                "ACCOUNTS_RECEIVABLE",
                "CREDIT",
                savedPayment.getAmountPaise(),
                "Payment received via " + savedPayment.getPaymentMethod() + (savedPayment.getReferenceId() != null ? " Ref: " + savedPayment.getReferenceId() : ""),
                "PAYMENT",
                savedPayment.getId(),
                adminId
        );

        publishPaymentReceived(savedPayment.getSocietyId(), savedPayment.getFlatId(), savedPayment.getAptCode(),
                savedPayment.getAmountPaise(), savedPayment.getReferenceId(), savedPayment.getId());

        return savedPayment;
    }
    /**
     * Entry point for a signature-verified payment.captured webhook. Runs under a lock on the
     * PaymentOrder row so duplicate deliveries are serialised, and never rejects money that
     * Razorpay has captured: anything that cannot be applied to the bill becomes advance.
     */
    @Transactional
    public void handleCapturedPayment(String rzpOrderId, String rzpPaymentId, long amountPaise, String currency) {
        PaymentOrder order = paymentOrderRepository.findByRazorpayOrderIdForUpdate(rzpOrderId).orElse(null);
        if (order == null) {
            log.error("Unknown Razorpay order_id={} for captured payment_id={}", rzpOrderId, rzpPaymentId);
            return;
        }
        // razorpay_payment_id is the only duplicate key: one order can be captured several times
        // (UPI retries), and each capture is real money.
        if (paymentRepository.findByRazorpayPaymentId(rzpPaymentId).isPresent()
                || advanceService.hasAdvanceForPayment(rzpPaymentId)) {
            log.info("Duplicate webhook for razorpay_payment_id={}, skipping", rzpPaymentId);
            return;
        }

        boolean currencyOk = "INR".equalsIgnoreCase(currency);
        if (currencyOk && amountPaise == order.getAmountPaise()) {
            recordPayment(order.getBillId(), java.math.BigDecimal.valueOf(amountPaise), "ONLINE", rzpPaymentId,
                    AppTime.today(), rzpOrderId, rzpPaymentId);
            return;
        }

        // Captured, but not what the order asked for. Hold all of it as credit and ask a human to look.
        log.error("Captured payment needs review: order_id={} payment_id={} expected={} INR got={} {}",
                rzpOrderId, rzpPaymentId, order.getAmountPaise(), amountPaise, currency);
        String reason = currencyOk
                ? "amount " + amountPaise + " paise, order was " + order.getAmountPaise()
                : "currency " + currency + ", amount " + amountPaise;
        if (amountPaise > 0) {
            String aptCode = billRepository.findById(order.getBillId()).map(Bill::getAptCode).orElse(null);
            advanceService.recordOnlineAdvance(order.getSocietyId(), order.getFlatId(), aptCode, amountPaise,
                    order.getId(), rzpPaymentId,
                    "Online payment " + rzpPaymentId + " needs review (" + reason + "); held as credit");
            publishPaymentReceived(order.getSocietyId(), order.getFlatId(), aptCode, amountPaise, rzpPaymentId, null);
        }
        order.setStatus("PAID");
        paymentOrderRepository.save(order);
        notifyReviewers(order.getSocietyId(), "Payment needs review",
                "Online payment " + rzpPaymentId + " for order " + rzpOrderId + " did not match the order ("
                        + reason + "). It is held as credit for the flat; please review.");
    }

    /**
     * A signature-verified payment.failed webhook. Only an order still waiting for its first
     * capture becomes FAILED: a failure that arrives after a capture (a retry that failed, or a
     * late delivery) must not undo a PAID order.
     */
    @Transactional
    public void handleFailedPayment(String rzpOrderId, String rzpPaymentId) {
        PaymentOrder order = paymentOrderRepository.findByRazorpayOrderIdForUpdate(rzpOrderId).orElse(null);
        if (order == null) {
            log.error("Unknown Razorpay order_id={} for failed payment_id={}", rzpOrderId, rzpPaymentId);
            return;
        }
        if (!"CREATED".equals(order.getStatus())) {
            log.info("Ignoring payment.failed for order {} (payment {}): order is already {}",
                    rzpOrderId, rzpPaymentId, order.getStatus());
            return;
        }
        order.setStatus("FAILED");
        paymentOrderRepository.save(order);
        log.info("Marked order {} as FAILED for payment {}", rzpOrderId, rzpPaymentId);
    }

    /**
     * Records a captured online payment. Applies what the bill still owes and holds any excess
     * (or all of it, if the bill is PAID or VOID) as resident advance. Never rejects as "not
     * payable": the money has already been taken. Returns the payments row, or null when the
     * whole amount went to advance.
     */
    @Transactional
    public Payment recordPayment(UUID billId, java.math.BigDecimal amount, String method, String refId, java.time.LocalDate date,
                                  String rzpOrderId, String rzpPaymentId) {
        advanceService.lockWithOpenBills(billId); // an excess pays the flat's other bills
        Bill bill = billRepository.findByIdForUpdate(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        PaymentOrder order = rzpOrderId == null ? null
                : paymentOrderRepository.findByRazorpayOrderIdForUpdate(rzpOrderId).orElse(null);

        long amountPaise = amount.longValueExact();
        boolean payable = SubmittedPaymentService.isPayable(bill);
        long outstanding = payable ? Math.max(0L, bill.outstandingPaise()) : 0L;
        long applied = Math.min(Math.max(amountPaise, 0L), outstanding);
        long excess = amountPaise - applied;

        Payment savedPayment = null;
        if (applied > 0) {
            Payment payment = new Payment();
            payment.setSocietyId(bill.getSocietyId());
            payment.setBillId(bill.getId());
            payment.setFlatId(bill.getFlatId());
            payment.setAptCode(bill.getAptCode());
            payment.setAmountPaise(applied);
            payment.setPaymentMethod(method);
            payment.setPaymentDate(date);
            payment.setReferenceId(refId);
            payment.setRazorpayOrderId(rzpOrderId);
            payment.setRazorpayPaymentId(rzpPaymentId);
            payment.setStatus("CONFIRMED");
            // No admin id for webhook
            savedPayment = paymentRepository.saveAndFlush(payment);

            long newPaidAmount = bill.getAmountPaidPaise() + applied;
            bill.setAmountPaidPaise(newPaidAmount);
            bill.setStatus(bill.outstandingPaise() <= 0 ? "PAID" : "PARTIALLY_PAID");
            billRepository.save(bill);

            // Paired entries: Dr BANK / Cr ACCOUNTS_RECEIVABLE
            ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "BANK", "DEBIT", applied, "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
            ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "ACCOUNTS_RECEIVABLE", "CREDIT", applied, "Online Payment Ref: " + refId, "PAYMENT", savedPayment.getId(), null);
        }

        if (excess > 0) {
            String description = "Online payment " + rzpPaymentId + " exceeded dues; held as credit";
            if (rzpPaymentId == null) {
                advanceService.recordAdvance(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), excess,
                        "ADVANCE", order != null ? order.getId() : null, description, null);
            } else if (advanceService.hasAdvanceForPayment(rzpPaymentId)) {
                log.info("Advance for razorpay_payment_id={} already recorded, skipping excess {}", rzpPaymentId, excess);
            } else {
                advanceService.recordOnlineAdvance(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), excess,
                        order != null ? order.getId() : null, rzpPaymentId, description);
            }
            log.warn("Online payment {} exceeded dues on bill {} (status {}): {} paise held as advance",
                    rzpPaymentId, bill.getId(), bill.getStatus(), excess);
            advanceService.applyToOpenBills(bill.getSocietyId(), bill.getFlatId(), null);
        }

        if (order != null) {
            order.setStatus("PAID");
            paymentOrderRepository.save(order);
        }

        if (amountPaise > 0) {
            publishPaymentReceived(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), amountPaise, refId,
                    savedPayment != null ? savedPayment.getId() : null);
        }
        return savedPayment;
    }

    /** L2: money of a UTR the committee confirmed went to the flat's credit; the residents are told (no receipt). */
    void publishCreditHeld(UUID societyId, UUID flatId, String aptCode, long amountPaise, String reference) {
        publishPaymentReceived(societyId, flatId, aptCode, amountPaise, reference, null);
    }

    private void publishPaymentReceived(UUID societyId, UUID flatId, String aptCode, long amountPaise,
                                        String reference, UUID paymentId) {
        for (Resident resident : residentRepository.findByFlatIdAndStatus(flatId, "ACTIVE")) {
            eventPublisher.publishEvent(new com.apartmentledger.accounting.event.PaymentReceivedEvent(
                    societyId, resident.getId(), resident.getEmail(), aptCode, amountPaise, reference, paymentId));
        }
    }

    private void notifyReviewers(UUID societyId, String title, String body) {
        for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", REVIEWER_ROLES)) {
            notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "PAYMENT_REVIEW",
                    title, body, "/admin/accounting/advances", null);
        }
    }
}
