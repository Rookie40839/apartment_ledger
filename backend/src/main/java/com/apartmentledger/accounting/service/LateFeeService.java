package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.common.AppTime;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * When a bill past its due date gets a late fee: the night after the due date and then once a month, at most
 * one per calendar month (IST), and none while a payment the resident submitted waits for the committee (V4). The caller passes a bill that is unpaid and past due.
 *
 * <p>The night a fee is held back is kept on the bill, so that
 * <ul>
 *   <li>if the payment is rejected, or leaves part of the bill unpaid, the next nightly run adds one fee;
 *   <li>if it settles the bill and was made before that night, no fee is added;
 *   <li>if it settles the bill but was made that night or later, the fee is added on confirm and stays due.
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LateFeeService {

    private final BillRepository billRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final LateFeeWaiverRepository lateFeeWaiverRepository;

    /** The nightly run. {@code waiting}: the bill has a payment the committee has not decided on. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void runNightly(Bill bill, BillingConfig config, boolean waiting) {
        long fee = feeFor(bill, config);
        if (fee <= 0 || !eligible(bill)) {
            return;
        }
        if (!waiting) {
            charge(bill, fee);
            return;
        }
        if (bill.getLateFeeSkippedOn() == null) {
            bill.setLateFeeSkippedOn(AppTime.today());
            billRepository.save(bill);
        }
        log.info("Late fee held back for bill {}: a payment is waiting for confirmation", bill.getId());
    }

    /** Before a confirmed payment is applied that pays everything the bill still owes. Caller holds the bill lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void settleSkipped(Bill bill, LocalDate paymentDate) {
        LocalDate skippedOn = bill.getLateFeeSkippedOn();
        if (skippedOn == null) {
            return;
        }
        bill.setLateFeeSkippedOn(null);
        if (paymentDate.isBefore(skippedOn)) {
            return;
        }
        long fee = feeFor(bill, billingConfigRepository.findBySocietyId(bill.getSocietyId()).orElse(null));
        if (fee > 0 && eligible(bill)) {
            charge(bill, fee);
        }
    }

    /** Zero when the society charges no late fee, or the bill was due before late fees started. */
    private static long feeFor(Bill bill, BillingConfig config) {
        if (config == null || config.getLateFeeValuePaise() == null || config.getLateFeeValuePaise() <= 0) {
            return 0;
        }
        if (config.getLateFeeEffectiveFrom() != null && bill.getDueDate().isBefore(config.getLateFeeEffectiveFrom())) {
            return 0;
        }
        if ("FLAT".equals(config.getLateFeeType())) {
            return config.getLateFeeValuePaise();
        }
        return "PERCENTAGE".equals(config.getLateFeeType())
                ? (bill.getBaseAmountPaise() * config.getLateFeeValuePaise()) / 10000 : 0;
    }

    private void charge(Bill bill, long fee) {
        bill.setLateFeePaise(bill.getLateFeePaise() + fee);
        bill.setTotalPaise(bill.getBaseAmountPaise() + bill.getLateFeePaise());
        bill.setStatus("OVERDUE");
        bill.setLateFeeSkippedOn(null);
        billRepository.save(bill);

        // Dr ACCOUNTS_RECEIVABLE / Cr LATE_FEE, by the system (no user)
        String description = "Late fee applied for " + bill.getBillingMonth();
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "ACCOUNTS_RECEIVABLE", "DEBIT",
                fee, description, "BILL", bill.getId(), null);
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "LATE_FEE", "CREDIT",
                fee, description, "BILL", bill.getId(), null);
        log.info("Applied late fee of {} to bill {}", fee, bill.getId());
    }

    /**
     * By date, not by time of day: no LATE_FEE credit and no late fee waiver on this bill this calendar month, nor
     * since the last monthly turn of its due date. A bill due on the 28th is charged on the 29th of each month, not
     * on the 29th and again on the 1st. Comes from the ledger and the waivers, not from bill.lateFeePaise (a waiver
     * resets that to 0). Never before lateFeeFrom.
     */
    private boolean eligible(Bill bill) {
        LocalDate today = AppTime.today();
        if (bill.getLateFeeFrom() != null && today.isBefore(bill.getLateFeeFrom())) {
            return false;
        }
        LocalDate due = bill.getDueDate();
        LocalDate turn = due.plusMonths(ChronoUnit.MONTHS.between(due, today.minusDays(1))).plusDays(1);
        LocalDate monthStart = today.withDayOfMonth(1);
        LocalDate since = turn.isBefore(monthStart) ? turn : monthStart;
        return ledgerEntryRepository.findByReferenceTypeAndReferenceId("BILL", bill.getId()).stream()
                .filter(e -> "LATE_FEE".equals(e.getAccountType()) && "CREDIT".equals(e.getEntryType()))
                .allMatch(e -> day(e.getCreatedAt()).isBefore(since))
                && lateFeeWaiverRepository.findByBillId(bill.getId()).stream()
                .allMatch(w -> day(w.getCreatedAt()).isBefore(since));
    }

    private static LocalDate day(ZonedDateTime at) {
        return at.withZoneSameInstant(AppTime.ZONE).toLocalDate();
    }
}
