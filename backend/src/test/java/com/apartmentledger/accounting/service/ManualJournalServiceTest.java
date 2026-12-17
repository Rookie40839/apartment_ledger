package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.ManualJournalRequest;
import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.common.exception.BadRequestException;
import java.util.ArrayList;
import java.util.List;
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

    final List<LedgerEntry> ledger = new ArrayList<>();
    LedgerService ledgerService;
    ManualJournalService service;
    UUID societyId = UUID.randomUUID();
    UUID adminId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        AdvanceServiceTest.FakeLedger.wire(ledgerEntryRepository, ledger);
        ledgerService = new LedgerService(ledgerEntryRepository);
        service = new ManualJournalService(ledgerService, journalEntryRepository);
        when(journalEntryRepository.save(any(JournalEntry.class))).thenAnswer(i -> {
            JournalEntry j = i.getArgument(0);
            j.setId(UUID.randomUUID());
            return j;
        });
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

    /** W4: these belong to the bills; the hint names what to use instead. */
    @ParameterizedTest
    @ValueSource(strings = {"ACCOUNTS_RECEIVABLE", "RESIDENT_ADVANCE", "WRITE_OFF"})
    void aJournalTouchingDuesOrCreditIsRejectedOnEitherSide(String account) {
        rejected(request(account, "MANUAL", 100L, "x", UUID.randomUUID()));
        rejected(request("BANK", account, 100L, "x", null));
        String message = assertThrows(BadRequestException.class,
                () -> service.recordManualJournal(request("MANUAL", account, 100L, "x", null), adminId)).getMessage();
        assertTrue(message.contains("write off the bill"), message);
    }

    @Test
    void aJournalNamingAFlatIsRejected() {
        rejected(request("EXPENSE", "BANK", 100L, "x", UUID.randomUUID()));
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
    void listReturnsTheSocietysJournals() {
        JournalEntry j = new JournalEntry();
        when(journalEntryRepository.findBySocietyIdOrderByEntryDateDesc(societyId)).thenReturn(List.of(j));

        assertEquals(List.of(j), service.listJournals(societyId));
    }
}
