package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.dto.ExpenseReportResponse;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.IndianFormat;
import com.apartmentledger.accounting.entity.LedgerEntry;
import org.apache.poi.ss.SpreadsheetVersion;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

@Service
public class ExcelExportService {

    public byte[] generateDefaultersListExcel(List<DefaulterReportResponse> defaulters) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Defaulters List");
            Map<String, CellStyle> moneyStyles = new HashMap<>();

            // Header Font
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.BLUE.getIndex());

            // Header Cell Style
            CellStyle headerCellStyle = workbook.createCellStyle();
            headerCellStyle.setFont(headerFont);

            // Row for Header
            Row headerRow = sheet.createRow(0);

            // Header columns
            String[] columns = {"Flat Code", "Total Due Amount", "Unpaid Bills Count", "Notes"};
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerCellStyle);
            }

            // Fill data
            int rowIdx = 1;
            for (DefaulterReportResponse defaulter : defaulters) {
                Row row = sheet.createRow(rowIdx++);

                row.createCell(0).setCellValue(defaulter.getFlatCode());
                money(row, 1, defaulter.getTotalDuePaise() == null ? 0 : defaulter.getTotalDuePaise(), moneyStyles);
                row.createCell(2).setCellValue(defaulter.getUnpaidBillsCount());
                row.createCell(3).setCellValue("");
            }

            // Auto-size columns
            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    private static final String[] LEDGER_COLUMNS = {"Date", "Account Type", "Entry Type", "Amount", "Description", "Ref Type"};
    private static final int[] LEDGER_WIDTHS = {32, 24, 12, 14, 60, 20}; // characters; fitting them would need every row in memory

    /** Writes the rows as they come, keeping only the latest 100 in memory. A full sheet continues on a new one. */
    public void writeLedgerExcel(Stream<LedgerEntry> entries, OutputStream out) throws IOException {
        writeLedgerExcel(entries, out, SpreadsheetVersion.EXCEL2007.getMaxRows());
    }

    void writeLedgerExcel(Stream<LedgerEntry> entries, OutputStream out, int maxRowsPerSheet) throws IOException {
        SXSSFWorkbook workbook = new SXSSFWorkbook(100);
        workbook.setCompressTempFiles(true);
        try (workbook) {
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.BLUE.getIndex());
            CellStyle headerCellStyle = workbook.createCellStyle();
            headerCellStyle.setFont(headerFont);

            Sheet sheet = ledgerSheet(workbook, headerCellStyle);
            int rowIdx = 1;
            for (LedgerEntry entry : (Iterable<LedgerEntry>) entries::iterator) {
                if (rowIdx == maxRowsPerSheet) {
                    sheet = ledgerSheet(workbook, headerCellStyle);
                    rowIdx = 1;
                }
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(entry.getCreatedAt().toString());
                row.createCell(1).setCellValue(entry.getAccountType());
                row.createCell(2).setCellValue(entry.getEntryType());
                row.createCell(3).setCellValue(entry.getAmountPaise() / 100.0);
                row.createCell(4).setCellValue(entry.getDescription());
                row.createCell(5).setCellValue(entry.getReferenceType());
            }
            workbook.write(out);
        } finally {
            workbook.dispose(); // the temporary files; close() alone leaves them in this version of POI
        }
    }

    private static Sheet ledgerSheet(Workbook workbook, CellStyle headerStyle) {
        int number = workbook.getNumberOfSheets() + 1;
        Sheet sheet = workbook.createSheet(number == 1 ? "Ledger Entries" : "Ledger Entries " + number);
        header(sheet, 0, headerStyle, LEDGER_COLUMNS);
        for (int i = 0; i < LEDGER_WIDTHS.length; i++) {
            sheet.setColumnWidth(i, LEDGER_WIDTHS[i] * 256);
        }
        return sheet;
    }

    public byte[] generateCollectionReportExcel(List<CollectionReportResponse> collections) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Collection Report");
            Map<String, CellStyle> moneyStyles = new HashMap<>();

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.BLUE.getIndex());

            CellStyle headerCellStyle = workbook.createCellStyle();
            headerCellStyle.setFont(headerFont);

            Row headerRow = sheet.createRow(0);

            String[] columns = {"Flat Code", "Total Collected", "Payments Count", "Last Payment Date", "Flagged (needs review)",
                    "Entered By", "Confirmed By", "Paid From Credit"};
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerCellStyle);
            }

            int rowIdx = 1;
            for (CollectionReportResponse collection : collections) {
                Row row = sheet.createRow(rowIdx++);

                row.createCell(0).setCellValue(collection.getFlatCode());
                money(row, 1, collection.getTotalCollectedPaise() == null ? 0 : collection.getTotalCollectedPaise(), moneyStyles);
                row.createCell(2).setCellValue(collection.getPaymentsCount());
                row.createCell(3).setCellValue(collection.getLastPaymentDate() != null ? collection.getLastPaymentDate().toString() : "N/A");
                money(row, 4, collection.getFlaggedPaise() == null ? 0 : collection.getFlaggedPaise(), moneyStyles);
                row.createCell(5).setCellValue(String.join(", ", collection.getEnteredBy()));
                row.createCell(6).setCellValue(String.join(", ", collection.getConfirmedBy()));
                money(row, 7, collection.getPaidFromCreditPaise(), moneyStyles);
            }

            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    // ---- CS-005: shared helpers and the three new exports ----

    /** A numeric cell in rupees (so it still sums in Excel), shown with Indian grouping. */
    private static void money(Row row, int column, long paise, Map<String, CellStyle> styles) {
        Workbook workbook = row.getSheet().getWorkbook();
        String format = IndianFormat.excelFormat(paise);
        CellStyle style = styles.computeIfAbsent(format, f -> {
            CellStyle created = workbook.createCellStyle();
            created.setDataFormat(workbook.createDataFormat().getFormat(f));
            return created;
        });
        Cell cell = row.createCell(column);
        cell.setCellValue(paise / 100.0);
        cell.setCellStyle(style);
    }

    private static CellStyle bold(Workbook workbook) {
        Font font = workbook.createFont();
        font.setBold(true);
        CellStyle style = workbook.createCellStyle();
        style.setFont(font);
        return style;
    }

    private static Row header(Sheet sheet, int rowIndex, CellStyle style, String... columns) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < columns.length; i++) {
            Cell cell = row.createCell(i);
            cell.setCellValue(columns[i]);
            cell.setCellStyle(style);
        }
        return row;
    }

    private byte[] write(Workbook workbook, int columns) throws IOException {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int s = 0; s < workbook.getNumberOfSheets(); s++) {
                for (int i = 0; i < columns; i++) {
                    workbook.getSheetAt(s).autoSizeColumn(i);
                }
            }
            workbook.write(out);
            return out.toByteArray();
        }
    }

    public byte[] generateExpenseReportExcel(ExpenseReportResponse report) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Expenses");
            CellStyle bold = bold(workbook);
            Map<String, CellStyle> styles = new HashMap<>();
            sheet.createRow(0).createCell(0).setCellValue("Expenses " + IndianFormat.date(report.from())
                    + " to " + IndianFormat.date(report.to()));
            header(sheet, 2, bold, "Category", "Date", "Vendor", "Description", "Amount (Rs.)");
            int r = 3;
            for (ExpenseReportResponse.CategoryTotal group : report.categories()) {
                for (ExpenseReportResponse.Item item : group.items()) {
                    Row row = sheet.createRow(r++);
                    row.createCell(0).setCellValue(group.categoryName());
                    row.createCell(1).setCellValue(IndianFormat.date(item.expenseDate()));
                    row.createCell(2).setCellValue(item.vendor() == null ? "" : item.vendor());
                    row.createCell(3).setCellValue(item.description() == null ? "" : item.description());
                    money(row, 4, item.amountPaise(), styles);
                }
                Row subtotal = sheet.createRow(r++);
                subtotal.createCell(0).setCellValue(group.categoryName() + " subtotal");
                subtotal.getCell(0).setCellStyle(bold);
                money(subtotal, 4, group.totalPaise(), styles);
            }
            Row total = sheet.createRow(r);
            total.createCell(0).setCellValue("Total");
            total.getCell(0).setCellStyle(bold);
            money(total, 4, report.totalPaise(), styles);
            return write(workbook, 5);
        }
    }

    public byte[] generateProfitAndLossExcel(ProfitAndLossResponse report) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Income and expenditure");
            CellStyle bold = bold(workbook);
            Map<String, CellStyle> styles = new HashMap<>();
            sheet.createRow(0).createCell(0).setCellValue("Income and expenditure " + IndianFormat.date(report.from())
                    + " to " + IndianFormat.date(report.to()));
            header(sheet, 2, bold, "Account", "Amount (Rs.)");
            int r = section(sheet, 3, bold, styles, "Income", report.incomeBreakdownPaise(),
                    "Total income", report.totalIncomePaise());
            r = section(sheet, r, bold, styles, "Expenditure", report.expenseBreakdownPaise(),
                    "Total expenditure", report.totalExpensePaise());
            Row net = sheet.createRow(r);
            net.createCell(0).setCellValue(report.netSurplusPaise() >= 0 ? "Net surplus" : "Net deficit");
            net.getCell(0).setCellStyle(bold);
            money(net, 1, report.netSurplusPaise(), styles);
            sheet.createRow(r + 2).createCell(0).setCellValue(report.basis());
            return write(workbook, 2);
        }
    }

    public byte[] generateBalanceSheetExcel(BalanceSheetResponse report) throws IOException {
        try (Workbook workbook = new XSSFWorkbook()) {
            Sheet sheet = workbook.createSheet("Balance sheet");
            CellStyle bold = bold(workbook);
            Map<String, CellStyle> styles = new HashMap<>();
            sheet.createRow(0).createCell(0).setCellValue("Balance sheet as of " + IndianFormat.date(AppTime.today()));
            header(sheet, 2, bold, "Account", "Amount (Rs.)");
            int r = section(sheet, 3, bold, styles, "Assets", report.assetsPaise(), "Total assets", report.totalAssetsPaise());
            r = section(sheet, r, bold, styles, "Liabilities and funds", report.liabilitiesAndEquityPaise(),
                    "Total liabilities and funds", report.totalLiabilitiesAndEquityPaise());
            if (!report.balanced()) {
                sheet.createRow(r).createCell(0).setCellValue("The two sides do not balance. Check the ledger.");
            }
            return write(workbook, 2);
        }
    }

    private static int section(Sheet sheet, int r, CellStyle bold, Map<String, CellStyle> styles, String heading,
                               Map<String, Long> lines, String totalLabel, long total) {
        Row head = sheet.createRow(r++);
        head.createCell(0).setCellValue(heading);
        head.getCell(0).setCellStyle(bold);
        if (lines != null) {
            for (Map.Entry<String, Long> line : lines.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                Row row = sheet.createRow(r++);
                row.createCell(0).setCellValue("    " + ReportPdfService.label(line.getKey()));
                money(row, 1, line.getValue() == null ? 0 : line.getValue(), styles);
            }
        }
        Row totalRow = sheet.createRow(r++);
        totalRow.createCell(0).setCellValue(totalLabel);
        totalRow.getCell(0).setCellStyle(bold);
        money(totalRow, 1, total, styles);
        return r;
    }
}
