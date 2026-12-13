package com.apartmentledger.accounting.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.LateFeeWaiverRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.operations.service.NotificationDispatchLog;
import com.apartmentledger.operations.service.NotificationService;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.rls.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountingScheduler {

    private final BillRepository billRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final LedgerService ledgerService;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final SocietyRepository societyRepository;
    private final TransactionTemplate transactionTemplate;
    private final LateFeeWaiverRepository lateFeeWaiverRepository;
    private final AdminRepository adminRepository;
    private final NotificationService notificationService;
    private final NotificationDispatchLog dispatchLog;

    static final List<String> ALERT_ROLES = List.of("ADMIN", "SUPER_ADMIN");

    // Runs every day at 2:00 AM IST
    @Scheduled(cron = "0 0 2 * * ?", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "processLateFees", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void processLateFees() {
        log.info("Starting Late Fee Processing Job");

        List<Society> societies = societyRepository.findAll();

        for (Society society : societies) {
            UUID societyId = society.getId();
            TenantContext.setTenantId(societyId.toString());
            try {
                processLateFeesForSociety(societyId);
                checkTrialBalance(societyId);
            } catch (RuntimeException e) {
                log.error("Nightly accounting job failed for society {}", societyId, e);
            } finally {
                TenantContext.clear();
            }
        }
        log.info("Finished Late Fee Processing Job");
    }

    /**
     * Overdue status and late fees for one society. Does not touch TenantContext: the nightly
     * loop sets it per society, and a request already carries the caller's society.
     * Every unpaid bill past its due date (IST) becomes OVERDUE whether or not the society
     * charges late fees (MB-006); fees are then added only if a positive late fee is set.
     */
    public void processLateFeesForSociety(UUID societyId) {
        LocalDate today = AppTime.today();
        transactionTemplate.executeWithoutResult(status -> {
            List<Bill> overdueBills = billRepository
                    .findBySocietyIdAndStatusIn(societyId, List.of("PENDING", "PARTIALLY_PAID", "OVERDUE")).stream()
                    .filter(bill -> bill.getDueDate() != null && bill.getDueDate().isBefore(today))
                    .toList();
            for (Bill bill : overdueBills) {
                if (!"OVERDUE".equals(bill.getStatus())) {
                    bill.setStatus("OVERDUE");
                    billRepository.save(bill);
                }
            }

            BillingConfig config = billingConfigRepository.findBySocietyId(societyId).orElse(null);
            if (config == null || config.getLateFeeValuePaise() == null || config.getLateFeeValuePaise() <= 0) {
                return;
            }

            for (Bill bill : overdueBills) {

                // Monthly recurring late fee. Eligibility comes from the ledger and the
                // waivers, not from bill.lateFeePaise (a waiver resets that to 0).
                boolean canApplyLateFee = lateFeeEligible(bill);

                if (canApplyLateFee) {
                    long lateFee = 0;
                    if ("FLAT".equals(config.getLateFeeType())) {
                        lateFee = config.getLateFeeValuePaise();
                    } else if ("PERCENTAGE".equals(config.getLateFeeType())) {
                        lateFee = (bill.getBaseAmountPaise() * config.getLateFeeValuePaise()) / 10000;
                    }

                    if (lateFee > 0) {
                        bill.setLateFeePaise(bill.getLateFeePaise() + lateFee);
                        bill.setTotalPaise(bill.getBaseAmountPaise() + bill.getLateFeePaise());
                        bill.setStatus("OVERDUE");
                        billRepository.save(bill);

                        // Record Late Fee in Ledger: Dr ACCOUNTS_RECEIVABLE / Cr LATE_FEE
                        ledgerService.recordEntry(
                                societyId,
                                bill.getFlatId(),
                                bill.getAptCode(),
                                "ACCOUNTS_RECEIVABLE",
                                "DEBIT",
                                lateFee,
                                "Late fee applied for " + bill.getBillingMonth(),
                                "BILL",
                                bill.getId(),
                                null // System user
                        );
                        ledgerService.recordEntry(
                                societyId,
                                bill.getFlatId(),
                                bill.getAptCode(),
                                "LATE_FEE",
                                "CREDIT",
                                lateFee,
                                "Late fee applied for " + bill.getBillingMonth(),
                                "BILL",
                                bill.getId(),
                                null // System user
                        );
                        log.info("Applied late fee of {} to bill {}", lateFee, bill.getId());
                    }
                }
            }
        });
    }

    /**
     * LD-006: the books must balance. If total debits and credits differ, tell every active
     * ADMIN and SUPER_ADMIN, once per day (notification_dispatch).
     */
    public void checkTrialBalance(UUID societyId) {
        LocalDate today = AppTime.today();
        transactionTemplate.executeWithoutResult(status -> {
            TrialBalanceResponse tb = ledgerService.generateTrialBalance(societyId);
            long difference = tb.getTotalDebits() - tb.getTotalCredits();
            if (difference == 0) {
                return;
            }
            log.error("Trial balance does not balance for society {}: debits {} credits {}", societyId,
                    tb.getTotalDebits(), tb.getTotalCredits());
            String body = String.format("Total debits (Rs. %s) and credits (Rs. %s) differ by Rs. %s. "
                            + "Check the ledger and the latest manual journals.",
                    rupees(tb.getTotalDebits()), rupees(tb.getTotalCredits()), rupees(Math.abs(difference)));
            for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(societyId, "ACTIVE", ALERT_ROLES)) {
                if (!dispatchLog.claim(societyId, "TRIAL_BALANCE_ALERT", societyId, admin.getId(), today)) continue;
                notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "TRIAL_BALANCE_ALERT",
                        "The books do not balance", body, "/admin/ledger", admin.getEmail());
            }
        });
    }

    private static String rupees(long paise) {
        return String.format("%d.%02d", paise / 100, paise % 100);
    }

    /**
     * A bill may get a late fee only if it had no LATE_FEE credit and no late fee waiver in the
     * last 30 days.
     */
    boolean lateFeeEligible(Bill bill) {
        ZonedDateTime thirtyDaysAgo = ZonedDateTime.now().minusDays(30);
        boolean recentFee = ledgerEntryRepository.findByReferenceTypeAndReferenceId("BILL", bill.getId()).stream()
                .filter(e -> "LATE_FEE".equals(e.getAccountType()) && "CREDIT".equals(e.getEntryType()))
                .anyMatch(e -> !e.getCreatedAt().isBefore(thirtyDaysAgo));
        if (recentFee) {
            return false;
        }
        return lateFeeWaiverRepository.findByBillId(bill.getId()).stream()
                .noneMatch(w -> !w.getCreatedAt().isBefore(thirtyDaysAgo));
    }
}

