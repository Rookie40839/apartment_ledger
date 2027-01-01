package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import jakarta.persistence.EntityManager;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The whole ledger as a spreadsheet. Rows go from the database to a temporary file a few at a time, so the memory
 * it needs does not grow with the ledger: building 236,000 rows in memory once stopped the server.
 */
@Service
@RequiredArgsConstructor
public class LedgerExportService {

    private final LedgerEntryRepository ledgerEntryRepository;
    private final ExcelExportService excelExportService;
    private final EntityManager entityManager;

    /** The caller deletes the file. One transaction, because the driver only reads in pieces inside one. */
    @Transactional(readOnly = true)
    public Path export(UUID societyId) throws IOException {
        Path file = Files.createTempFile("ledger-", ".xlsx");
        try (Stream<LedgerEntry> entries = ledgerEntryRepository.streamBySocietyId(societyId);
             OutputStream out = Files.newOutputStream(file)) {
            excelExportService.writeLedgerExcel(entries.peek(entityManager::detach), out);
            return file;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(file);
            throw e;
        }
    }
}
