package com.apartmentledger.accounting.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualJournalService {

    static final int MAX_DESCRIPTION_LENGTH = 500;

    private final LedgerService ledgerService;
    private final JournalEntryRepository journalEntryRepository;

    @Transactional(readOnly = true)
    public List<JournalEntry> listJournals(UUID societyId) {
        return journalEntryRepository.findBySocietyIdOrderByEntryDateDesc(societyId);
    }

    /** request.societyId must already be the caller's society (the controller sets it from the JWT). */
    @Auditable(module = "ACCOUNTING", action = "RECORD_JOURNAL")
    @Transactional
    public JournalEntry recordManualJournal(ManualJournalRequest request, UUID adminId) {
        String debit = request.getDebitAccountType();
        String credit = request.getCreditAccountType();
        if (debit == null || !LedgerAccounts.ALL.contains(debit)) {
            throw new BadRequestException("Unknown debit account: " + debit);
        }
        if (credit == null || !LedgerAccounts.ALL.contains(credit)) {
            throw new BadRequestException("Unknown credit account: " + credit);
        }
        if (LedgerAccounts.NOT_IN_JOURNALS.contains(debit) || LedgerAccounts.NOT_IN_JOURNALS.contains(credit)) {
            throw new BadRequestException("A manual journal cannot change what a flat owes or its credit, because the bill "
                    + "would not change with it. To give up dues, write off the bill. Otherwise void the bill, waive its "
                    + "late fee, add a special charge or record a refund.");
        }
        if (debit.equals(credit)) {
            throw new BadRequestException("Debit and credit accounts must be different");
        }
        Long amount = request.getAmountPaise();
        if (amount == null || amount <= 0) {
            throw new BadRequestException("Journal amount must be greater than zero");
        }
        String description = request.getDescription() == null ? "" : request.getDescription().trim();
        if (description.isEmpty()) {
            throw new BadRequestException("Description is required");
        }
        if (description.length() > MAX_DESCRIPTION_LENGTH) {
            throw new BadRequestException("Description must be at most " + MAX_DESCRIPTION_LENGTH + " characters");
        }

        if (request.getFlatId() != null) {
            throw new BadRequestException("A manual journal is for the whole society and cannot name a flat");
        }

        UUID societyId = request.getSocietyId();
        JournalEntry journal = new JournalEntry();
        journal.setSocietyId(societyId);
        journal.setEntryDate(AppTime.today());
        journal.setDebitAccount(debit);
        journal.setDebitAmountPaise(amount);
        journal.setCreditAccount(credit);
        journal.setCreditAmountPaise(amount);
        journal.setDescription(description);
        journal.setCreatedBy(adminId);
        journal = journalEntryRepository.save(journal);

        ledgerService.recordEntry(societyId, null, "SOCIETY", debit, "DEBIT", amount, description, "JOURNAL", journal.getId(), adminId);
        ledgerService.recordEntry(societyId, null, "SOCIETY", credit, "CREDIT", amount, description, "JOURNAL", journal.getId(), adminId);
        return journal;
    }
}
