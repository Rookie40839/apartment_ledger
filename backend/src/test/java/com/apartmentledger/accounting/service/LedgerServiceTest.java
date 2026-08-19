package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.JournalEntry;
import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.JournalEntryRepository;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class LedgerServiceTest {

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @InjectMocks
    private LedgerService ledgerService;

    private UUID societyId;
    private UUID flatId;

    @BeforeEach
    void setUp() {
        societyId = UUID.randomUUID();
        flatId = UUID.randomUUID();
    }

    @Test
    void testRecordEntry() {
        when(ledgerEntryRepository.save(any(LedgerEntry.class))).thenAnswer(i -> i.getArguments()[0]);

        ledgerService.recordEntry(
                societyId, flatId, "APT101",
                "MAINTENANCE_INCOME", "DEBIT", 100000L, "Monthly",
                "BILL", UUID.randomUUID(), UUID.randomUUID()
        );

        verify(ledgerEntryRepository, times(1)).save(any(LedgerEntry.class));
    }
}
