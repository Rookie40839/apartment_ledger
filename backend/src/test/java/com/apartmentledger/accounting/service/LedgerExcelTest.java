package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.apartmentledger.accounting.entity.LedgerEntry;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

class LedgerExcelTest {

    private static LedgerEntry entry(int n) {
        LedgerEntry e = new LedgerEntry();
        e.setAccountType("BANK");
        e.setEntryType("DEBIT");
        e.setAmountPaise(n * 100L + 50);
        e.setDescription("Entry " + n);
        return e;
    }

    private static XSSFWorkbook write(Stream<LedgerEntry> entries, int maxRows) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExcelExportService().writeLedgerExcel(entries, out, maxRows);
        return new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void everyRowIsThereAlsoThoseNoLongerInMemory() throws Exception {
        try (XSSFWorkbook book = write(IntStream.rangeClosed(1, 350).mapToObj(LedgerExcelTest::entry), 1000)) {
            assertEquals(1, book.getNumberOfSheets());
            assertEquals(350, book.getSheet("Ledger Entries").getLastRowNum());
            Row first = book.getSheetAt(0).getRow(1);
            assertEquals("BANK", first.getCell(1).getStringCellValue());
            assertEquals(1.5, first.getCell(3).getNumericCellValue());
            assertEquals("Entry 350", book.getSheetAt(0).getRow(350).getCell(4).getStringCellValue());
        }
    }

    @Test
    void aFullSheetContinuesOnANewOneWithItsOwnHeader() throws Exception {
        try (XSSFWorkbook book = write(IntStream.rangeClosed(1, 10).mapToObj(LedgerExcelTest::entry), 5)) {
            assertEquals(3, book.getNumberOfSheets()); // 4 + 4 + 2 rows
            assertEquals("Date", book.getSheet("Ledger Entries 2").getRow(0).getCell(0).getStringCellValue());
            assertEquals("Entry 5", book.getSheet("Ledger Entries 2").getRow(1).getCell(4).getStringCellValue());
            assertEquals(2, book.getSheet("Ledger Entries 3").getLastRowNum());
        }
    }

    @Test
    void anEmptyLedgerHasOnlyTheHeader() throws Exception {
        try (XSSFWorkbook book = write(Stream.empty(), 5)) {
            assertEquals(0, book.getSheetAt(0).getLastRowNum());
        }
    }
}
