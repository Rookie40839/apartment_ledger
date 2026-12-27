package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.RecurringExpenseTemplateRequest;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.rls.TenantContext;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringExpenseService {

    /** A template that fails this many nights in a row is switched off. */
    static final int MAX_FAILED_NIGHTS = 3;
    /** Who can author an expense when the admin who set it up has left, in order of preference. */
    private static final List<String> AUTHOR_ROLES = List.of("SUPER_ADMIN", "ADMIN", "ACCOUNTANT");

    private final RecurringExpenseTemplateRepository templateRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final LedgerService ledgerService;
    private final SocietyRepository societyRepository;
    private final AdminRepository adminRepository;
    private final CommitteeAlerts committeeAlerts;
    private final TransactionTemplate transactionTemplate;

    @Auditable(module = "ACCOUNTING", action = "CREATE_RECURRING_EXPENSE")
    @Transactional
    public RecurringExpenseTemplate create(UUID societyId, RecurringExpenseTemplateRequest request, UUID adminId) {
        if (expenseCategoryRepository.findById(request.getCategoryId())
                .filter(c -> c.getSocietyId().equals(societyId)).isEmpty()) {
            throw new BadRequestException("Choose one of your society's expense categories");
        }
        RecurringExpenseTemplate template = new RecurringExpenseTemplate();
        template.setSocietyId(societyId);
        template.setCreatedBy(adminId);
        template.setCategoryId(request.getCategoryId());
        template.setTitle(request.getTitle());
        template.setDescription(request.getDescription());
        template.setAmountPaise(request.getAmountPaise());
        template.setVendorName(request.getVendorName());
        template.setCronExpression(request.getCronExpression());
        template.setNextRunAt(firstRun(request.getCronExpression()));
        return templateRepository.save(template);
    }

    /** Recurring schedules are IST wall-clock times. */
    private static ZonedDateTime firstRun(String cron) {
        ZonedDateTime next;
        try {
            next = CronExpression.parse(cron).next(AppTime.now());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("The schedule is not valid");
        }
        if (next == null) {
            throw new BadRequestException("The schedule never runs");
        }
        return next;
    }

    @Auditable(module = "ACCOUNTING", action = "STOP_RECURRING_EXPENSE")
    @Transactional
    public RecurringExpenseTemplate stop(UUID societyId, UUID templateId) {
        // The lock: a run that is posting it finishes first, and the next one sees it stopped.
        RecurringExpenseTemplate template = templateRepository.findByIdForUpdate(templateId)
                .filter(t -> t.getSocietyId().equals(societyId))
                .orElseThrow(() -> new ResourceNotFoundException("Recurring expense not found"));
        template.setActive(false);
        return templateRepository.save(template);
    }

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
                // One transaction per expense: it, its ledger pair and the next run time, or none of them. Again
                // while it is still due, for runs missed while the job was down.
                while (Boolean.TRUE.equals(transactionTemplate.execute(status -> post(templateId, now)))) {
                    log.info("Recurring expense template {} is still due", templateId);
                }
            } catch (RuntimeException e) {
                failed++;
                log.error("Failed to post recurring expense template {} of society {}", templateId, societyId, e);
                countFailure(templateId);
            }
        }
        return failed;
    }

    /** Posts the run that is due, if any. True when another one is due already. */
    private boolean post(UUID templateId, ZonedDateTime now) {
        RecurringExpenseTemplate template = templateRepository.findByIdForUpdate(templateId).orElse(null);
        // Read again under the lock: another run may have posted it, or someone switched it off.
        if (template == null || !template.isActive() || template.getNextRunAt() == null
                || !template.getNextRunAt().isBefore(now)) {
            return false;
        }
        String description = "Recurring: " + template.getTitle();
        UUID author = template.getCreatedBy();
        if (author == null || adminRepository.findById(author).filter(a -> "ACTIVE".equals(a.getStatus())).isEmpty()) {
            Admin substitute = adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(template.getSocietyId(), "ACTIVE")
                    .stream().filter(a -> AUTHOR_ROLES.contains(a.getRole()))
                    // min keeps the first of equals, and the list is oldest first.
                    .min(Comparator.comparingInt(a -> AUTHOR_ROLES.indexOf(a.getRole())))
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

        // From the run just posted, not from now, so a missed one is not skipped. At most one a day.
        ZonedDateTime nextRun = CronExpression.parse(template.getCronExpression())
                .next(expense.getExpenseDate().atTime(LocalTime.MAX).atZone(AppTime.ZONE));
        if (nextRun == null) {
            throw new IllegalStateException("The schedule has no next run: " + template.getCronExpression());
        }
        template.setNextRunAt(nextRun);
        template.setFailedNights(0);
        template.setLastFailedOn(null);
        templateRepository.save(template);
        log.info("Generated recurring expense for template: {}", template.getId());
        return nextRun.isBefore(now);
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
