package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.rls.TenantContext;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringExpenseService {

    /** A template that fails this many nights in a row is switched off. */
    static final int MAX_FAILED_NIGHTS = 3;

    private final RecurringExpenseTemplateRepository templateRepository;
    private final ExpenseRepository expenseRepository;
    private final LedgerService ledgerService;
    private final SocietyRepository societyRepository;
    private final AdminRepository adminRepository;
    private final CommitteeAlerts committeeAlerts;
    private final TransactionTemplate transactionTemplate;

    // Run every day at 1 AM IST
    @Scheduled(cron = "0 0 1 * * ?", zone = AppTime.ZONE_ID)
    @SchedulerLock(name = "generateRecurringExpenses", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void generateRecurringExpenses() {
        log.info("Running recurring expenses job at {}", AppTime.now());
        for (Society society : societyRepository.findAll()) {
            UUID societyId = society.getId();
            TenantContext.setTenantId(societyId.toString());
            try {
                boolean ok = false;
                try {
                    ok = generateRecurringExpensesForSociety(societyId) == 0;
                } catch (RuntimeException e) {
                    log.error("Recurring expenses failed for society {}", societyId, e);
                }
                if (!ok) {
                    committeeAlerts.jobFailed(societyId, "RECURRING_EXPENSES_FAILED", "recurring expenses run");
                }
            } finally {
                TenantContext.clear();
            }
        }
    }

    /**
     * Posts every recurring expense of one society that is due, without touching TenantContext.
     * Returns how many could not be posted.
     */
    public int generateRecurringExpensesForSociety(UUID societyId) {
        ZonedDateTime now = AppTime.now();
        List<UUID> due = templateRepository.findBySocietyIdAndActiveTrueAndNextRunAtBefore(societyId, now).stream()
                .map(RecurringExpenseTemplate::getId).toList();
        int failed = 0;
        for (UUID templateId : due) {
            try {
                // One transaction per template: the expense, its ledger pair and the next run time, or none of them.
                transactionTemplate.executeWithoutResult(status -> post(templateId, now));
            } catch (RuntimeException e) {
                failed++;
                log.error("Failed to post recurring expense template {} of society {}", templateId, societyId, e);
                countFailure(templateId);
            }
        }
        return failed;
    }

    private void post(UUID templateId, ZonedDateTime now) {
        RecurringExpenseTemplate template = templateRepository.findByIdForUpdate(templateId).orElse(null);
        // Read again under the lock: another run may have posted it, or someone switched it off.
        if (template == null || !template.isActive() || template.getNextRunAt() == null
                || !template.getNextRunAt().isBefore(now)) {
            return;
        }
        String description = "Recurring: " + template.getTitle();
        UUID author = template.getCreatedBy();
        if (author == null || adminRepository.findById(author).filter(a -> "ACTIVE".equals(a.getStatus())).isEmpty()) {
            Admin substitute = adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(template.getSocietyId(), "ACTIVE")
                    .stream().filter(a -> "SUPER_ADMIN".equals(a.getRole())).findFirst()
                    .orElseThrow(() -> new IllegalStateException("No active admin to post recurring expenses as"));
            author = substitute.getId();
            description += " (posted as " + substitute.getFullName() + ": the admin who set it up is no longer active)";
        }

        Expense expense = new Expense();
        expense.setSocietyId(template.getSocietyId());
        expense.setCategoryId(template.getCategoryId());
        // The day it was due (IST), so a night the job missed does not move it into another month.
        expense.setExpenseDate(template.getNextRunAt().withZoneSameInstant(AppTime.ZONE).toLocalDate());
        expense.setAmountPaise(template.getAmountPaise());
        expense.setVendor(template.getVendorName());
        expense.setDescription(description);
        expense.setIsRecurring(true);
        expense.setRecurringTemplateId(template.getId());
        expense.setCreatedBy(author);
        Expense saved = expenseRepository.save(expense);

        // Recorded as paid from the bank: Dr EXPENSE / Cr BANK.
        ledgerService.recordEntry(saved.getSocietyId(), null, null, "EXPENSE", "DEBIT", saved.getAmountPaise(),
                description, "EXPENSE", saved.getId(), author);
        ledgerService.recordEntry(saved.getSocietyId(), null, null, "BANK", "CREDIT", saved.getAmountPaise(),
                description, "EXPENSE", saved.getId(), author);

        ZonedDateTime nextRun = CronExpression.parse(template.getCronExpression()).next(now);
        if (nextRun == null) {
            throw new IllegalStateException("The schedule has no next run: " + template.getCronExpression());
        }
        template.setNextRunAt(nextRun);
        template.setFailedNights(0);
        template.setLastFailedOn(null);
        templateRepository.save(template);
        log.info("Generated recurring expense for template: {}", template.getId());
    }

    /** Once per night, however often the job is started by hand. */
    private void countFailure(UUID templateId) {
        LocalDate today = AppTime.today();
        try {
            transactionTemplate.executeWithoutResult(status -> {
                RecurringExpenseTemplate template = templateRepository.findByIdForUpdate(templateId).orElse(null);
                if (template == null || today.equals(template.getLastFailedOn())) {
                    return;
                }
                template.setLastFailedOn(today);
                template.setFailedNights(template.getFailedNights() + 1);
                if (template.getFailedNights() >= MAX_FAILED_NIGHTS) {
                    template.setActive(false);
                    committeeAlerts.send(template.getSocietyId(), "RECURRING_EXPENSE_STOPPED", template.getId(),
                            "A recurring expense was switched off",
                            "\"" + template.getTitle() + "\" could not be posted " + MAX_FAILED_NIGHTS
                                    + " nights in a row, so it was switched off. Record the missed expense by hand, and set it up again.",
                            "/admin");
                }
                templateRepository.save(template);
            });
        } catch (RuntimeException e) {
            log.error("Could not count the failure of recurring expense template {}", templateId, e);
        }
    }
}
