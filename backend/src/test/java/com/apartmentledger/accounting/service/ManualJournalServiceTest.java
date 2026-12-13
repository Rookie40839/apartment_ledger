package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ManualJournalServiceTest {

    @Mock LedgerEntryRepository ledgerEntryRepository;
    @Mock JournalEntryRepository journalEntryRepository;
    @Mock FlatRepository flatRepository;
    @Mock ResidentRepository residentRepository;

    final List<LedgerEntry> ledger = new ArrayList<>();
    LedgerService ledgerService;
    ManualJournalService service;
    UUID societyId = UUID.randomUUID();
    UUID adminId = UUID.randomUUID();
    Flat flat;

    @BeforeEach
    void setUp() {
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        ledgerService = new LedgerService(ledgerEntryRepository);
        service = new ManualJournalService(ledgerService, journalEntryRepository, flatRepository, residentRepository);
        when(journalEntryRepository.save(any(JournalEntry.class))).thenAnswer(i -> {
            JournalEntry j = i.getArgument(0);
            j.setId(UUID.randomUUID());
            return j;
        });

        flat = new Flat();
        flat.setId(UUID.randomUUID());
        flat.setSocietyId(societyId);
        when(flatRepository.findById(flat.getId())).thenReturn(Optional.of(flat));
        Resident resident = new Resident();
        resident.setAptCode("A-101");
        when(residentRepository.findByFlatIdAndStatus(flat.getId(), "ACTIVE")).thenReturn(List.of(resident));
    }

    private ManualJournalRequest request(String debit, String credit, Long amount, String description, UUID flatId) {
        ManualJournalRequest r = new ManualJournalRequest();
        r.setSocietyId(societyId);
        r.setDebitAccountType(debit);
        r.setCreditAccountType(credit);
        r.setAmountPaise(amount);
        r.setDescription(description);
        r.setFlatId(flatId);
        return r;
    }

    private void rejected(ManualJournalRequest r) {
        assertThrows(BadRequestException.class, () -> service.recordManualJournal(r, adminId));
        assertTrue(ledger.isEmpty());
        verify(journalEntryRepository, never()).save(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"CASH", "bank", "ASSETS", ""})
    void unknownDebitAccountIsRejected(String account) {
        rejected(request(account, "BANK", 100L, "x", null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CASH", "bank", "ASSETS", ""})
    void unknownCreditAccountIsRejected(String account) {
        rejected(request("BANK", account, 100L, "x", null));
    }

    @Test
    void missingAccountIsRejected() {
        rejected(request(null, "BANK", 100L, "x", null));
        rejected(request("BANK", null, 100L, "x", null));
    }

    @Test
    void sameDebitAndCreditIsRejected() {
        rejected(request("BANK", "BANK", 100L, "x", null));
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, -1L, -100_00L})
    void nonPositiveAmountIsRejected(long amount) {
        rejected(request("EXPENSE", "BANK", amount, "x", null));
    }

    @Test
    void missingAmountIsRejected() {
        rejected(request("EXPENSE", "BANK", null, "x", null));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    void blankDescriptionIsRejected(String description) {
        rejected(request("EXPENSE", "BANK", 100L, description, null));
    }

    @Test
    void descriptionOver500CharactersIsRejected() {
        rejected(request("EXPENSE", "BANK", 100L, "x".repeat(501), null));
    }

    @Test
    void descriptionOfExactly500CharactersIsAccepted() {
        service.recordManualJournal(request("EXPENSE", "BANK", 100L, "x".repeat(500), null), adminId);
        assertEquals(2, ledger.size());
    }

    @Test
    void arOrAdvanceJournalWithoutAFlatIsRejected() {
        rejected(request("ACCOUNTS_RECEIVABLE", "MANUAL", 100L, "x", null));
        rejected(request("BANK", "RESIDENT_ADVANCE", 100L, "x", null));
    }

    @Test
    void flatFromAnotherSocietyIsRejected() {
        Flat foreign = new Flat();
        foreign.setId(UUID.randomUUID());
        foreign.setSocietyId(UUID.randomUUID());
        when(flatRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        rejected(request("ACCOUNTS_RECEIVABLE", "MANUAL", 100L, "x", foreign.getId()));
    }

    @Test
    void unknownFlatIsRejected() {
        rejected(request("ACCOUNTS_RECEIVABLE", "MANUAL", 100L, "x", UUID.randomUUID()));
    }

    @Test
    void flatOnASocietyOnlyJournalIsRejected() {
        rejected(request("EXPENSE", "BANK", 100L, "x", flat.getId()));
    }

    @Test
    void societyJournalPostsTwoLegsWithNoFlat() {
        service.recordManualJournal(request("EXPENSE", "BANK", 250_00L, "  Diesel  ", null), adminId);

        assertEquals(2, ledger.size());
        LedgerEntry debit = ledger.get(0);
        LedgerEntry credit = ledger.get(1);
        assertEquals("EXPENSE", debit.getAccountType());
        assertEquals("DEBIT", debit.getEntryType());
        assertEquals("BANK", credit.getAccountType());
        assertEquals("CREDIT", credit.getEntryType());
        assertEquals("Diesel", debit.getDescription());
        assertNull(debit.getFlatId());
        assertNull(credit.getFlatId());
    }

    @Test
    void arJournalCarriesTheFlatAndAptCodeOnBothLegs() {
        service.recordManualJournal(request("ACCOUNTS_RECEIVABLE", "MANUAL", 1_000_00L, "Repair recharge", flat.getId()), adminId);

        assertEquals(2, ledger.size());
        for (LedgerEntry e : ledger) {
            assertEquals(flat.getId(), e.getFlatId());
            assertEquals("A-101", e.getAptCode());
            assertEquals("JOURNAL", e.getReferenceType());
        }
    }

    @Test
    void flatLedgerAndBalanceSheetAgreeAfterAnArJournal() {
        // A bill first, so the flat already owes something.
        ledgerService.recordEntry(societyId, flat.getId(), "A-101", "ACCOUNTS_RECEIVABLE", "DEBIT", 5_000_00L, "bill", "BILL", UUID.randomUUID(), adminId);
        ledgerService.recordEntry(societyId, flat.getId(), "A-101", "MAINTENANCE_INCOME", "CREDIT", 5_000_00L, "bill", "BILL", UUID.randomUUID(), adminId);

        service.recordManualJournal(request("ACCOUNTS_RECEIVABLE", "MANUAL", 1_200_00L, "Repair recharge", flat.getId()), adminId);

        List<FlatLedgerEntryDto> flatLedger = ledgerService.getFlatLedger(societyId, flat.getId());
        long flatOwes = flatLedger.get(flatLedger.size() - 1).runningBalancePaise();
        BalanceSheetResponse sheet = ledgerService.getBalanceSheet(societyId);

        assertEquals(6_200_00L, flatOwes);
        assertEquals(flatOwes, sheet.assetsPaise().get("ACCOUNTS_RECEIVABLE"));
        assertTrue(sheet.balanced());
    }

    @Test
    void listReturnsTheSocietysJournals() {
        JournalEntry j = new JournalEntry();
        when(journalEntryRepository.findBySocietyIdOrderByEntryDateDesc(societyId)).thenReturn(List.of(j));

        assertEquals(List.of(j), service.listJournals(societyId));
    }
}
