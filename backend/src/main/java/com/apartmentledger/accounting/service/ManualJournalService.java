package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.exception.BadRequestException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ManualJournalService {

    static final int MAX_DESCRIPTION_LENGTH = 500;

    private final LedgerService ledgerService;
    private final JournalEntryRepository journalEntryRepository;
    private final FlatRepository flatRepository;
    private final ResidentRepository residentRepository;

    @Transactional(readOnly = true)
    public List<JournalEntry> listJournals(UUID societyId) {
        return journalEntryRepository.findBySocietyIdOrderByEntryDateDesc(societyId);
    }

    /** request.societyId must already be the caller's society (the controller sets it from the JWT). */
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

        UUID societyId = request.getSocietyId();
        boolean perFlat = LedgerAccounts.PER_FLAT.contains(debit) || LedgerAccounts.PER_FLAT.contains(credit);
        UUID flatId = null;
        String aptCode = "SOCIETY";
        if (perFlat) {
            if (request.getFlatId() == null) {
                throw new BadRequestException("A flat is required for a journal touching " + String.join(" or ", LedgerAccounts.PER_FLAT));
            }
            Flat flat = flatRepository.findById(request.getFlatId())
                    .filter(f -> societyId.equals(f.getSocietyId()))
                    .orElseThrow(() -> new BadRequestException("Flat not found in this society"));
            flatId = flat.getId();
            aptCode = aptCodeFor(flatId);
        } else if (request.getFlatId() != null) {
            throw new BadRequestException("A flat applies only to journals touching " + String.join(" or ", LedgerAccounts.PER_FLAT));
        }

        JournalEntry journal = new JournalEntry();
        journal.setSocietyId(societyId);
        journal.setEntryDate(LocalDate.now(AppTime.ZONE));
        journal.setDebitAccount(debit);
        journal.setDebitAmountPaise(amount);
        journal.setCreditAccount(credit);
        journal.setCreditAmountPaise(amount);
        journal.setDescription(description);
        journal.setCreatedBy(adminId);
        journal = journalEntryRepository.save(journal);

        // Both legs carry the flat, so a society-side leg (BANK, MANUAL, ...) still traces back to it.
        ledgerService.recordEntry(societyId, flatId, aptCode, debit, "DEBIT", amount, description, "JOURNAL", journal.getId(), adminId);
        ledgerService.recordEntry(societyId, flatId, aptCode, credit, "CREDIT", amount, description, "JOURNAL", journal.getId(), adminId);
        return journal;
    }

    /** Same rule as bill generation: an active resident's aptCode, else any past resident's, else UNASSIGNED. */
    private String aptCodeFor(UUID flatId) {
        return residentRepository.findByFlatIdAndStatus(flatId, "ACTIVE").stream().map(Resident::getAptCode).findFirst()
                .or(() -> residentRepository.findByFlatId(flatId).stream().map(Resident::getAptCode).findFirst())
                .orElse("UNASSIGNED");
    }
}
