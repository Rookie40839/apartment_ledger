package com.apartmentledger.accounting.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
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
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountingScheduler {

    private final BillRepository billRepository;
    private final BillingConfigRepository billingConfigRepository;
    private final LedgerService ledgerService;
    private final PaymentRepository paymentRepository;
    private final LateFeeService lateFeeService;
    private final SocietyRepository societyRepository;
    private final TransactionTemplate transactionTemplate;
    private final AdminRepository adminRepository;
    private final NotificationService notificationService;
    private final NotificationDispatchLog dispatchLog;

    private static final List<String> UNPAID = List.of("PENDING", "PARTIALLY_PAID", "OVERDUE");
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
     * charges late fees (MB-006); {@link LateFeeService} then decides on a fee.
     */
    public void processLateFeesForSociety(UUID societyId) {
        LocalDate today = AppTime.today();
        BillingConfig config = billingConfigRepository.findBySocietyId(societyId).orElse(null);
        List<UUID> candidates = billRepository.findBySocietyIdAndStatusIn(societyId, UNPAID).stream()
                .filter(bill -> isPastDue(bill, today))
                .map(Bill::getId)
                .toList();
        // One short transaction per bill: one bad bill does not undo the others, and no bill stays locked for long.
        for (UUID billId : candidates) {
            try {
                transactionTemplate.executeWithoutResult(status -> processOverdueBill(billId, config, today));
            } catch (RuntimeException e) {
                log.error("Nightly overdue run failed for bill {} of society {}", billId, societyId, e);
            }
        }
    }

    /** The list above was read without a lock, so the bill may have been paid or voided since. */
    private void processOverdueBill(UUID billId, BillingConfig config, LocalDate today) {
        Bill bill = billRepository.findByIdForUpdate(billId).orElse(null);
        if (bill == null || !UNPAID.contains(bill.getStatus()) || !isPastDue(bill, today)
                || bill.getTotalPaise() <= bill.getAmountPaidPaise()) {
            return;
        }
        if (!"OVERDUE".equals(bill.getStatus())) {
            bill.setStatus("OVERDUE");
            billRepository.save(bill);
        }
        lateFeeService.runNightly(bill, config, paymentRepository.isWaiting(billId));
    }

    private static boolean isPastDue(Bill bill, LocalDate today) {
        return bill.getDueDate() != null && bill.getDueDate().isBefore(today);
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
}
