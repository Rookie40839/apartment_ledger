package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.entity.LateFeeWaiver;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.ConflictException;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.UUID;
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
 *
 * <p>L1: the date the resident paid decides, not the date anyone confirms or records it. Fees charged on a night
 * after that date are removed when the payment, with them gone, pays everything the bill owes. Fees charged on
 * or before it stay, and a part payment removes nothing.
 *
 * <p>A FLAT fee is always the same amount. A PERCENTAGE fee is on the part of the bill still unpaid; earlier late
 * fees are not part of it, so there is no fee on a fee.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LateFeeService {

    private static final String CHANGED = "This payment changed since you opened it; review it again";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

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

    /**
     * The held-back fee {@link #settleSkipped} would add for a payment made on {@code paymentDate} that pays
     * everything the bill still owes; 0 when it adds none. Changes nothing.
     */
    public long skippedFeeDue(Bill bill, LocalDate paymentDate) {
        LocalDate skippedOn = bill.getLateFeeSkippedOn();
        if (skippedOn == null || paymentDate.isBefore(skippedOn)) {
            return 0;
        }
        long fee = feeFor(bill, billingConfigRepository.findBySocietyId(bill.getSocietyId()).orElse(null));
        return fee > 0 && eligible(bill) ? fee : 0;
    }

    /** Before a confirmed payment is applied that pays everything the bill still owes. Caller holds the bill lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void settleSkipped(Bill bill, LocalDate paymentDate) {
        long fee = skippedFeeDue(bill, paymentDate);
        bill.setLateFeeSkippedOn(null);
        if (fee > 0) {
            charge(bill, fee);
        }
    }

    /**
     * Late fees still on the bill that were charged on a night (IST) after {@code paymentDate}. A waiver always
     * clears every fee there is, so what is left on the bill is its newest fees: never more than lateFeePaise.
     * Zero on a bill with a write-off: the committee already settled what it gives up there.
     */
    public long feesChargedAfter(Bill bill, LocalDate paymentDate) {
        if (paymentDate == null || bill.getLateFeePaise() <= 0 || bill.getWrittenOffPaise() > 0) {
            return 0;
        }
        long charged = ledgerEntryRepository.findByReferenceTypeAndReferenceId("BILL", bill.getId()).stream()
                .filter(LateFeeService::isLateFee)
                .filter(e -> day(e.getCreatedAt()).isAfter(paymentDate))
                .mapToLong(LedgerEntry::getAmountPaise).sum();
        return Math.min(charged, bill.getLateFeePaise());
    }

    /** What {@link #removeFeesChargedAfter} would take off if this payment were applied now; 0 unless that settles the bill. */
    public long feesRemovedBy(Bill bill, long amountPaise, LocalDate paymentDate) {
        long fees = feesChargedAfter(bill, paymentDate);
        return fees > 0 && amountPaise == bill.outstandingPaise() - fees ? fees : 0;
    }

    /**
     * L2: the same for a UTR part that may be more than the bill owes, the rest becoming credit: the fees go
     * when the part covers the bill without them.
     */
    public long feesRemovedByAtLeast(Bill bill, long amountPaise, LocalDate paymentDate) {
        long fees = feesChargedAfter(bill, paymentDate);
        return fees > 0 && amountPaise >= bill.outstandingPaise() - fees ? fees : 0;
    }

    /** Nobody removes a fee without having seen it: {@code expected} is the number their screen showed. */
    public static void requireSeen(long removedPaise, Long expected) {
        if (expected == null ? removedPaise > 0 : expected != removedPaise) {
            throw new ConflictException(CHANGED);
        }
    }

    /** Takes {@link #feesChargedAfter} off the bill: Dr LATE_FEE / Cr ACCOUNTS_RECEIVABLE. Caller holds the bill lock. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void removeFeesChargedAfter(Bill bill, LocalDate paymentDate, UUID actorId) {
        long fees = feesChargedAfter(bill, paymentDate);
        if (fees <= 0) {
            return;
        }
        bill.setLateFeePaise(bill.getLateFeePaise() - fees);
        bill.setTotalPaise(bill.getTotalPaise() - fees);
        billRepository.save(bill);

        String reason = "Paid on " + DAY.format(paymentDate) + ", before this fee was charged";
        LateFeeWaiver waiver = new LateFeeWaiver();
        waiver.setSocietyId(bill.getSocietyId());
        waiver.setBillId(bill.getId());
        waiver.setAptCode(bill.getAptCode());
        waiver.setWaivedAmountPaise(fees);
        waiver.setReason(reason);
        waiver.setWaivedBy(actorId);
        lateFeeWaiverRepository.save(waiver);

        String description = "Late fee removed. " + reason;
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "LATE_FEE", "DEBIT",
                fees, description, "LATE_FEE_WAIVER", bill.getId(), actorId);
        ledgerService.recordEntry(bill.getSocietyId(), bill.getFlatId(), bill.getAptCode(), "ACCOUNTS_RECEIVABLE", "CREDIT",
                fees, description, "LATE_FEE_WAIVER", bill.getId(), actorId);
        log.info("Removed {} of late fees from bill {}", fees, bill.getId());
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
        long unpaid = Math.max(0L, bill.getBaseAmountPaise() - bill.getAmountPaidPaise() - bill.getWrittenOffPaise());
        return "PERCENTAGE".equals(config.getLateFeeType()) ? (unpaid * config.getLateFeeValuePaise()) / 10000 : 0;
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
                .filter(LateFeeService::isLateFee)
                .allMatch(e -> day(e.getCreatedAt()).isBefore(since))
                && lateFeeWaiverRepository.findByBillId(bill.getId()).stream()
                .allMatch(w -> day(w.getCreatedAt()).isBefore(since));
    }

    private static boolean isLateFee(LedgerEntry e) {
        return "LATE_FEE".equals(e.getAccountType()) && "CREDIT".equals(e.getEntryType());
    }

    private static LocalDate day(ZonedDateTime at) {
        return at.withZoneSameInstant(AppTime.ZONE).toLocalDate();
    }
}
