package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.BillWriteOffDto;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillWriteOff;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillWriteOffRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * W4: the committee gives up on what a bill still owes, in full or in part: Dr WRITE_OFF / Cr
 * ACCOUNTS_RECEIVABLE. The written-off part is no longer owed, so it gets no late fee or reminder and
 * is not in the defaulters report. A write-off made by mistake can be reversed.
 */
@Service
@RequiredArgsConstructor
public class BillWriteOffService {

    static final int MAX_REASON = 500;

    private final BillRepository billRepository;
    private final BillWriteOffRepository writeOffRepository;
    private final PaymentRepository paymentRepository;
    private final AdminRepository adminRepository;
    private final LedgerService ledgerService;
    private final AdvanceService advanceService;

    @Auditable(module = "ACCOUNTING", action = "WRITE_OFF_BILL")
    @Transactional
    public void writeOff(UUID societyId, UUID billId, Long amountPaise, String reason, UUID adminId) {
        String why = requireReason(reason);
        Bill bill = lock(societyId, billId);
        if (!SubmittedPaymentService.isPayable(bill)) {
            throw new BadRequestException("This bill owes nothing (status: " + bill.getStatus() + ")");
        }
        if (paymentRepository.isWaiting(billId)) {
            throw new ConflictException("A payment for this bill is waiting for confirmation. Confirm or reject it first.");
        }
        long outstanding = bill.outstandingPaise();
        if (amountPaise == null || amountPaise <= 0 || amountPaise > outstanding) {
            throw new BadRequestException("The amount must be more than 0 and at most what the bill still owes (Rs. "
                    + String.format("%d.%02d", outstanding / 100, outstanding % 100) + ")");
        }

        bill.setWrittenOffPaise(bill.getWrittenOffPaise() + amountPaise);
        if (bill.outstandingPaise() == 0) {
            bill.setStatus("WRITTEN_OFF");
        }
        billRepository.save(bill);

        BillWriteOff row = new BillWriteOff();
        row.setSocietyId(societyId);
        row.setBillId(billId);
        row.setAptCode(bill.getAptCode());
        row.setAmountPaise(amountPaise);
        row.setReason(why);
        row.setWrittenOffBy(adminId);
        writeOffRepository.save(row);

        post(bill, LedgerAccounts.WRITE_OFF, LedgerAccounts.ACCOUNTS_RECEIVABLE, amountPaise,
                "Dues written off", "WRITE_OFF", adminId);
    }

    /** Undoes everything written off on the bill; it is owed again, and the flat's credit pays it. */
    @Auditable(module = "ACCOUNTING", action = "REVERSE_BILL_WRITE_OFF")
    @Transactional
    public void reverse(UUID societyId, UUID billId, String reason, UUID adminId) {
        String why = requireReason(reason);
        advanceService.lockWithOpenBills(billId);
        Bill bill = lock(societyId, billId);
        List<BillWriteOff> rows = writeOffRepository.findByBillIdAndReversedAtIsNull(billId);
        if (rows.isEmpty()) {
            throw new BadRequestException("Nothing on this bill is written off");
        }
        long amount = rows.stream().mapToLong(BillWriteOff::getAmountPaise).sum();
        ZonedDateTime now = AppTime.now();
        for (BillWriteOff row : rows) {
            row.setReversedBy(adminId);
            row.setReversedAt(now);
            row.setReversalReason(why);
            writeOffRepository.save(row);
        }
        bill.setWrittenOffPaise(bill.getWrittenOffPaise() - amount);
        bill.setStatus(bill.getDueDate().isBefore(AppTime.today()) ? "OVERDUE"
                : bill.getAmountPaidPaise() > 0 ? "PARTIALLY_PAID" : "PENDING");
        billRepository.save(bill);

        post(bill, LedgerAccounts.ACCOUNTS_RECEIVABLE, LedgerAccounts.WRITE_OFF, amount,
                "Write-off reversed", "WRITE_OFF_REVERSAL", adminId);
        // Credit the flat got while nothing was owed pays the bill now.
        advanceService.applyToOpenBills(societyId, bill.getFlatId(), adminId);
    }

    /** Every write-off of the society, newest first, reversed ones too. */
    @Transactional(readOnly = true)
    public List<BillWriteOffDto> list(UUID societyId) {
        List<BillWriteOff> rows = writeOffRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
        Map<UUID, String> names = adminRepository.findAllById(rows.stream()
                        .flatMap(w -> Stream.of(w.getWrittenOffBy(), w.getReversedBy() == null ? w.getWrittenOffBy() : w.getReversedBy()))
                        .filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(Admin::getId, Admin::getFullName));
        return rows.stream().map(w -> new BillWriteOffDto(w.getId(), w.getBillId(), w.getAptCode(), w.getAmountPaise(),
                w.getReason(), names.get(w.getWrittenOffBy()), w.getCreatedAt(),
                w.getReversedBy() == null ? null : names.get(w.getReversedBy()), w.getReversedAt(), w.getReversalReason())).toList();
    }

    private Bill lock(UUID societyId, UUID billId) {
        return billRepository.findByIdForUpdate(billId)
                .filter(b -> b.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Bill not found"));
    }

    /** The flat sees these lines in its ledger, so they carry no reason: that is on the bill_write_offs row. */
    private void post(Bill bill, String debit, String credit, long amount, String what, String reference, UUID adminId) {
        String description = what + " for bill month " + bill.getBillingMonth();
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), debit, "DEBIT", amount,
                description, reference, bill.getId(), adminId);
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), credit, "CREDIT", amount,
                description, reference, bill.getId(), adminId);
    }

    private static String requireReason(String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty() || why.length() > MAX_REASON) {
            throw new BadRequestException("Give a reason of 1 to " + MAX_REASON + " characters");
        }
        return why;
    }
}
