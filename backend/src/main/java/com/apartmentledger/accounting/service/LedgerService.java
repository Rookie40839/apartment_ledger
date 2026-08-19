package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.TrialBalanceResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LedgerService {

    private final LedgerEntryRepository ledgerEntryRepository;

    @Transactional
    public LedgerEntry recordEntry(UUID societyId, UUID flatId, String aptCode, String accountType, 
                                   String entryType, Long amountPaise, String description, 
                                   String referenceType, UUID referenceId, UUID createdBy) {
        if (amountPaise <= 0) {
            throw new IllegalArgumentException("Ledger entry amount must be greater than zero");
        }

        LedgerEntry entry = new LedgerEntry();
        entry.setSocietyId(societyId);
        entry.setFlatId(flatId);
        entry.setAptCode(aptCode);
        entry.setAccountType(accountType);
        entry.setEntryType(entryType);
        entry.setAmountPaise(amountPaise);
        entry.setDescription(description);
        entry.setReferenceType(referenceType);
        entry.setReferenceId(referenceId);
        entry.setCreatedBy(createdBy);

        return ledgerEntryRepository.save(entry);
    }

    @Transactional(readOnly = true)
    public TrialBalanceResponse generateTrialBalance(UUID societyId) {
        List<LedgerEntry> allEntries = ledgerEntryRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);
        
        Map<String, Long> balances = new HashMap<>();
        long totalDebits = 0;
        long totalCredits = 0;

        for (LedgerEntry entry : allEntries) {
            long currentBal = balances.getOrDefault(entry.getAccountType(), 0L);
            if ("DEBIT".equals(entry.getEntryType())) {
                balances.put(entry.getAccountType(), currentBal + entry.getAmountPaise());
                totalDebits += entry.getAmountPaise();
            } else if ("CREDIT".equals(entry.getEntryType())) {
                balances.put(entry.getAccountType(), currentBal - entry.getAmountPaise());
                totalCredits += entry.getAmountPaise();
            }
        }

        TrialBalanceResponse response = new TrialBalanceResponse();
        response.setSocietyId(societyId);
        response.setAccountBalancesPaise(balances);
        response.setTotalDebits(totalDebits);
        response.setTotalCredits(totalCredits);
        return response;
    }
}
