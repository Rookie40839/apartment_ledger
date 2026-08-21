package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.BillingConfig;
import com.apartmentledger.accounting.repository.BillRepository;
import com.apartmentledger.accounting.repository.BillingConfigRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.config.TenantStatementInspector;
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
    private final SocietyRepository societyRepository;
    private final TransactionTemplate transactionTemplate;

    // Runs every day at 2:00 AM
    @Scheduled(cron = "0 0 2 * * ?")
    public void processLateFees() {
        log.info("Starting Late Fee Processing Job");
        
        List<Society> societies = societyRepository.findAll();
        LocalDate today = LocalDate.now();

        for (Society society : societies) {
            UUID societyId = society.getId();
            TenantStatementInspector.setTenantId(societyId.toString());
            try {
                transactionTemplate.executeWithoutResult(status -> {
                    BillingConfig config = billingConfigRepository.findBySocietyId(societyId).orElse(null);
                    if (config == null || config.getLateFeeValuePaise() == null || config.getLateFeeValuePaise() <= 0) {
                        return;
                    }

                    // Find all unpaid bills that are past due
                    List<Bill> overdueBills = billRepository.findBySocietyIdAndStatusIn(societyId, List.of("PENDING", "PARTIALLY_PAID"));

                    for (Bill bill : overdueBills) {
                        if (bill.getDueDate().isBefore(today) && bill.getLateFeePaise() == 0) {
                            long lateFee = 0;
                            if ("FLAT".equals(config.getLateFeeType())) {
                                lateFee = config.getLateFeeValuePaise();
                            } else if ("PERCENTAGE".equals(config.getLateFeeType())) {
                                lateFee = (bill.getBaseAmountPaise() * config.getLateFeeValuePaise()) / 10000;
                            }

                            if (lateFee > 0) {
                                bill.setLateFeePaise(lateFee);
                                bill.setTotalPaise(bill.getBaseAmountPaise() + lateFee);
                                bill.setStatus("OVERDUE");
                                billRepository.save(bill);

                                // Record Late Fee in Ledger
                                ledgerService.recordEntry(
                                        societyId,
                                        bill.getFlatId(),
                                        bill.getAptCode(),
                                        "LATE_FEE",
                                        "DEBIT",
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
            } finally {
                TenantStatementInspector.clear();
            }
        }
        log.info("Finished Late Fee Processing Job");
    }
}
