package com.apartmentledger.accounting.service;

import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import com.apartmentledger.accounting.entity.Expense;
import com.apartmentledger.accounting.entity.RecurringExpenseTemplate;
import com.apartmentledger.accounting.repository.ExpenseRepository;
import com.apartmentledger.accounting.repository.RecurringExpenseTemplateRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.TenantStatementInspector;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class RecurringExpenseService {

    private final RecurringExpenseTemplateRepository templateRepository;
    private final ExpenseRepository expenseRepository;
    private final LedgerService ledgerService;
    private final SocietyRepository societyRepository;
    private final TransactionTemplate transactionTemplate;

    // Run every day at 1 AM
    @Scheduled(cron = "0 0 1 * * ?")
    @SchedulerLock(name = "generateRecurringExpenses", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
    public void generateRecurringExpenses() {
        ZonedDateTime now = ZonedDateTime.now();
        log.info("Running recurring expenses job at {}", now);

        List<Society> societies = societyRepository.findAll();
        // Use a system user UUID for automated actions
        UUID systemUserId = UUID.fromString("00000000-0000-0000-0000-000000000000");

        for (Society society : societies) {
            TenantStatementInspector.setTenantId(society.getId().toString());
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    List<RecurringExpenseTemplate> templates = templateRepository.findByActiveTrueAndNextRunAtBefore(now);
                    
                    for (RecurringExpenseTemplate template : templates) {
                        try {
                            // Generate expense
                            Expense expense = new Expense();
                            expense.setSocietyId(template.getSocietyId());
                            expense.setCategoryId(template.getCategoryId());
                            expense.setExpenseDate(LocalDate.now());
                            expense.setAmountPaise(template.getAmountPaise());
                            expense.setVendor(template.getVendorName());
                            expense.setDescription("Recurring: " + template.getTitle());
                            expense.setIsRecurring(true);
                            expense.setRecurringTemplateId(template.getId());
                            expense.setCreatedBy(systemUserId);
                            
                            Expense savedExpense = expenseRepository.save(expense);
                            
                            // Note: Actual payment (CASH/BANK out) might not happen automatically unless we assume auto-pay.
                            // Assuming it's recorded as an expense (Debit Expense, Credit Accounts Payable or Bank).
                            // If it's a paid expense, we debit the expense account, credit the bank account.
                            ledgerService.recordEntry(
                                    savedExpense.getSocietyId(),
                                    null,
                                    null,
                                    "EXPENSE", // Assuming EXPENSE category code
                                    "DEBIT",
                                    savedExpense.getAmountPaise(),
                                    savedExpense.getDescription(),
                                    "EXPENSE",
                                    savedExpense.getId(),
                                    systemUserId
                            );
                            
                            ledgerService.recordEntry(
                                    savedExpense.getSocietyId(),
                                    null,
                                    null,
                                    "BANK", // Assuming paid from BANK automatically
                                    "CREDIT",
                                    savedExpense.getAmountPaise(),
                                    savedExpense.getDescription(),
                                    "EXPENSE",
                                    savedExpense.getId(),
                                    systemUserId
                            );

                            // Update next run time
                            CronExpression cron = CronExpression.parse(template.getCronExpression());
                            ZonedDateTime nextRun = cron.next(now);
                            template.setNextRunAt(nextRun);
                            templateRepository.save(template);
                            
                            log.info("Generated recurring expense for template: {}", template.getId());
                            
                        } catch (Exception e) {
                            log.error("Failed to process recurring expense for template: {}", template.getId(), e);
                        }
                    }
                });
            } finally {
                TenantStatementInspector.clear();
            }
        }
    }
}
