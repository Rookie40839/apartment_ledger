package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualJournalService {

    private final LedgerService ledgerService;
    private final JournalEntryRepository journalEntryRepository;

    @Transactional
    public JournalEntry recordManualJournal(ManualJournalRequest request, UUID adminId) {
        if (request.getAmountPaise() <= 0) {
            throw new IllegalArgumentException("Journal amount must be greater than zero");
        }

        // 1. Create a JournalEntry wrapper to group the dual ledger entries
        JournalEntry journal = new JournalEntry();
        journal.setSocietyId(request.getSocietyId());
        journal.setEntryDate(java.time.LocalDate.now());
        journal.setDebitAccount(request.getDebitAccountType());
        journal.setDebitAmountPaise(request.getAmountPaise());
        journal.setCreditAccount(request.getCreditAccountType());
        journal.setCreditAmountPaise(request.getAmountPaise());
        journal.setDescription(request.getDescription());
        journal.setCreatedBy(adminId);
        journal = journalEntryRepository.save(journal);

        // 2. Record Debit Leg
        ledgerService.recordEntry(
                request.getSocietyId(),
                null,
                "SOCIETY",
                request.getDebitAccountType(),
                "DEBIT",
                request.getAmountPaise(),
                request.getDescription(),
                "JOURNAL",
                journal.getId(),
                adminId
        );

        // 3. Record Credit Leg
        ledgerService.recordEntry(
                request.getSocietyId(),
                null,
                "SOCIETY",
                request.getCreditAccountType(),
                "CREDIT",
                request.getAmountPaise(),
                request.getDescription(),
                "JOURNAL",
                journal.getId(),
                adminId
        );

        return journal;
    }
}
