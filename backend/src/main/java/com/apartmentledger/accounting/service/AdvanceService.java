package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.AdvanceBalanceDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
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

    /** True if an advance was already recorded for this reference (idempotency for webhooks). */
    @Transactional(readOnly = true)
    public boolean hasAdvanceFor(String referenceType, UUID referenceId) {
        if (referenceId == null) {
            return false;
        }
        return ledgerEntryRepository.findByReferenceTypeAndReferenceId(referenceType, referenceId).stream()
                .anyMatch(e -> ACCOUNT.equals(e.getAccountType()));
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
        if ("VOID".equals(bill.getStatus()) || "CANCELLED".equals(bill.getStatus())) {
            return null;
        }

        long outstanding = bill.getTotalPaise() - bill.getAmountPaidPaise();
        if (outstanding <= 0) {
            return null;
        }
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
        payment.setPaymentDate(LocalDate.now());
        payment.setStatus("CONFIRMED");
        payment.setRecordedBy(actorId);
        payment.setNotes("Applied from advance balance");
        Payment saved = paymentRepository.save(payment);

        long newPaid = bill.getAmountPaidPaise() + amount;
        bill.setAmountPaidPaise(newPaid);
        bill.setStatus(newPaid >= bill.getTotalPaise() ? "PAID" : "PARTIALLY_PAID");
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
    @Transactional
    public void recordRefund(UUID societyId, UUID flatId, long amountPaise, String note, UUID adminId) {
        requirePositive(amountPaise);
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

    private static void requirePositive(long amountPaise) {
        if (amountPaise <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }
    }
}
