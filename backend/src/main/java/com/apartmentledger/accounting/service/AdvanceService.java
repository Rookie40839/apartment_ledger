package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.dto.AdvanceBalanceDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Resident advance (credit) account. RESIDENT_ADVANCE is a liability: money the
 * society holds for a flat beyond what the flat owes. A credit balance on it is
 * money the flat can spend against future bills or have refunded.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdvanceService {

    public static final String ACCOUNT = "RESIDENT_ADVANCE";

    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final BillRepository billRepository;
    private final PaymentRepository paymentRepository;
    private final FlatRepository flatRepository;

    /** Credit balance of a flat's advance account: CREDIT minus DEBIT, in paise. */
    @Transactional(readOnly = true)
    public long balance(UUID societyId, UUID flatId) {
        return sum(ledgerEntryRepository
                .findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(societyId, flatId, ACCOUNT));
    }

    static long sum(List<LedgerEntry> advanceEntries) {
        long balance = 0L;
        for (LedgerEntry e : advanceEntries) {
            if ("CREDIT".equals(e.getEntryType())) {
                balance += e.getAmountPaise();
            } else if ("DEBIT".equals(e.getEntryType())) {
                balance -= e.getAmountPaise();
            }
        }
        return balance;
    }

    /**
     * True if credit was already held from this Razorpay payment. With the payments row, this is
     * the only duplicate key for captures: one order can be captured several times.
     */
    @Transactional(readOnly = true)
    public boolean hasAdvanceForPayment(String razorpayPaymentId) {
        if (razorpayPaymentId == null || razorpayPaymentId.isBlank()) {
            return false;
        }
        return ledgerEntryRepository.existsByRazorpayPaymentIdAndAccountType(razorpayPaymentId, ACCOUNT);
    }

    /** Flats in the society holding a positive advance balance. */
    @Transactional(readOnly = true)
    public List<AdvanceBalanceDto> listPositiveBalances(UUID societyId) {
        Map<UUID, Long> balances = new LinkedHashMap<>();
        Map<UUID, String> aptCodes = new LinkedHashMap<>();
        for (LedgerEntry e : ledgerEntryRepository.findBySocietyIdAndAccountTypeOrderByCreatedAtDesc(societyId, ACCOUNT)) {
            if (e.getFlatId() == null) {
                continue;
            }
            long delta = "CREDIT".equals(e.getEntryType()) ? e.getAmountPaise() : -e.getAmountPaise();
            balances.merge(e.getFlatId(), delta, Long::sum);
            aptCodes.putIfAbsent(e.getFlatId(), e.getAptCode()); // newest first, so latest apt code wins
        }
        List<AdvanceBalanceDto> result = new ArrayList<>();
        balances.forEach((flatId, bal) -> {
            if (bal > 0) {
                result.add(new AdvanceBalanceDto(flatId, aptCodes.get(flatId), bal));
            }
        });
        return result;
    }

    /** Money arrived that no bill can absorb: Dr BANK / Cr RESIDENT_ADVANCE. */
    @Transactional
    public void recordAdvance(UUID societyId, UUID flatId, String aptCode, long amountPaise,
                              String referenceType, UUID referenceId, String description, UUID actorId) {
        requirePositive(amountPaise);
        ledgerService.recordEntry(societyId, flatId, aptCode, "BANK", "DEBIT", amountPaise,
                description, referenceType, referenceId, actorId);
        ledgerService.recordEntry(societyId, flatId, aptCode, ACCOUNT, "CREDIT", amountPaise,
                description, referenceType, referenceId, actorId);
    }

    /**
     * Captured online money that no bill absorbs: Dr BANK / Cr RESIDENT_ADVANCE, reference ADVANCE
     * to the order, both rows stamped with the Razorpay payment id (unique per account).
     */
    @Transactional
    public void recordOnlineAdvance(UUID societyId, UUID flatId, String aptCode, long amountPaise,
                                    UUID orderId, String razorpayPaymentId, String description) {
        requirePositive(amountPaise);
        if (razorpayPaymentId == null || razorpayPaymentId.isBlank()) {
            throw new IllegalArgumentException("An online advance needs its razorpay_payment_id");
        }
        ledgerService.recordEntry(societyId, flatId, aptCode, "BANK", "DEBIT", amountPaise,
                description, "ADVANCE", orderId, null, razorpayPaymentId);
        ledgerService.recordEntry(societyId, flatId, aptCode, ACCOUNT, "CREDIT", amountPaise,
                description, "ADVANCE", orderId, null, razorpayPaymentId);
    }

    /**
     * Money already credited to receivables becomes credit for the flat (void of a
     * part-paid bill, waiver after payment): Dr ACCOUNTS_RECEIVABLE / Cr RESIDENT_ADVANCE.
     */
    @Transactional
    public void moveToAdvance(UUID societyId, UUID flatId, String aptCode, long amountPaise,
                              String referenceType, UUID referenceId, String description, UUID actorId) {
        requirePositive(amountPaise);
        ledgerService.recordEntry(societyId, flatId, aptCode, "ACCOUNTS_RECEIVABLE", "DEBIT", amountPaise,
                description, referenceType, referenceId, actorId);
        ledgerService.recordEntry(societyId, flatId, aptCode, ACCOUNT, "CREDIT", amountPaise,
                description, referenceType, referenceId, actorId);
    }

    /**
     * Spends the flat's advance against a bill's outstanding amount. Returns the
     * ADVANCE payment created, or null when there is no advance or nothing is owed.
     * Ledger: Dr RESIDENT_ADVANCE / Cr ACCOUNTS_RECEIVABLE, reference ADVANCE_APPLIED.
     */
    @Transactional
    public Payment applyAdvanceToBill(UUID societyId, UUID billId, UUID actorId) {
        Bill bill = billRepository.findByIdForUpdate(billId)
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
        if (!bill.getSocietyId().equals(societyId)) {
            throw new BadRequestException("Bill does not belong to this society");
        }
        if (!SubmittedPaymentService.isPayable(bill)) {
            return null;
        }

        // The resident says they already paid this bill: credit spent on it would make their payment unconfirmable.
        if (paymentRepository.isWaiting(bill.getId())) {
            return null;
        }

        long outstanding = bill.outstandingPaise();
        if (outstanding <= 0) {
            return null;
        }
        // Lock order is always bill, then flat: a refund racing on the same credit waits here.
        lockFlat(societyId, bill.getFlatId());
        long available = balance(societyId, bill.getFlatId());
        if (available <= 0) {
            return null;
        }
        long amount = Math.min(available, outstanding);

        Payment payment = new Payment();
        payment.setSocietyId(societyId);
        payment.setBillId(bill.getId());
        payment.setFlatId(bill.getFlatId());
        payment.setAptCode(bill.getAptCode());
        payment.setAmountPaise(amount);
        payment.setPaymentMethod("ADVANCE");
        payment.setPaymentDate(AppTime.today());
        payment.setStatus("CONFIRMED");
        payment.setRecordedBy(actorId);
        payment.setNotes("Applied from advance balance");
        Payment saved = paymentRepository.save(payment);

        long newPaid = bill.getAmountPaidPaise() + amount;
        bill.setAmountPaidPaise(newPaid);
        bill.setStatus(bill.outstandingPaise() <= 0 ? "PAID" : "PARTIALLY_PAID");
        billRepository.save(bill);

        String description = "Advance applied to bill";
        ledgerService.recordEntry(societyId, bill.getFlatId(), bill.getAptCode(), ACCOUNT, "DEBIT", amount,
                description, "ADVANCE_APPLIED", saved.getId(), actorId);
        ledgerService.recordEntry(societyId, bill.getFlatId(), bill.getAptCode(), "ACCOUNTS_RECEIVABLE", "CREDIT", amount,
                description, "ADVANCE_APPLIED", saved.getId(), actorId);

        log.info("Applied advance {} paise to bill {}", amount, bill.getId());
        return saved;
    }

    /**
     * Records a refund the committee has already paid out of the bank:
     * Dr RESIDENT_ADVANCE / Cr BANK, reference REFUND. No money is moved here.
     */
    @Auditable(module = "ACCOUNTING", action = "RECORD_REFUND")
    @Transactional
    public void recordRefund(UUID societyId, UUID flatId, long amountPaise, String note, UUID adminId) {
        requirePositive(amountPaise);
        // Two refunds at once must not both see the old balance: lock the flat, then read.
        lockFlat(societyId, flatId);
        List<LedgerEntry> entries = ledgerEntryRepository
                .findBySocietyIdAndFlatIdAndAccountTypeOrderByCreatedAtAsc(societyId, flatId, ACCOUNT);
        long available = sum(entries);
        if (amountPaise > available) {
            throw new BadRequestException("Refund amount exceeds advance balance (" + available + ")");
        }
        String aptCode = entries.get(entries.size() - 1).getAptCode();
        UUID refundId = UUID.randomUUID(); // links the two halves of the pair
        String description = "Refund of advance" + (note != null && !note.isBlank() ? ". " + note : "");
        ledgerService.recordEntry(societyId, flatId, aptCode, ACCOUNT, "DEBIT", amountPaise,
                description, "REFUND", refundId, adminId);
        ledgerService.recordEntry(societyId, flatId, aptCode, "BANK", "CREDIT", amountPaise,
                description, "REFUND", refundId, adminId);
    }

    private Flat lockFlat(UUID societyId, UUID flatId) {
        return flatRepository.findByIdForUpdate(flatId)
                .filter(f -> societyId.equals(f.getSocietyId()))
                .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
    }

    private static void requirePositive(long amountPaise) {
        if (amountPaise <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }
    }

    /**
     * Before a change to a bill that can leave its flat with credit: locks that bill and the flat's other
     * open bills in ascending id order, so {@link #applyToOpenBills} can spend the credit on them.
     */
    @Transactional
    public void lockWithOpenBills(UUID billId) {
        billRepository.findFlatId(billId).ifPresent(flatId -> {
            java.util.TreeSet<UUID> ids = new java.util.TreeSet<>(billRepository.findOpenBillIds(flatId));
            ids.add(billId);
            ids.forEach(billRepository::findByIdForUpdate);
        });
    }

    /**
     * Spends the flat's credit on its unpaid bills, oldest due date first. A bill with a payment waiting
     * for confirmation is skipped. Call it after every change that gives a flat credit, except money
     * held for a person to review; the caller took the locks with {@link #lockWithOpenBills}.
     */
    @Transactional
    public void applyToOpenBills(UUID societyId, UUID flatId, UUID actorId) {
        if (balance(societyId, flatId) <= 0) {
            return;
        }
        for (UUID billId : billRepository.findOpenBillIds(flatId)) {
            applyAdvanceToBill(societyId, billId, actorId);
        }
    }
}
