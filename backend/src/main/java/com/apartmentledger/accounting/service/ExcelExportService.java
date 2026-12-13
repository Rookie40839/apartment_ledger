package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.entity.LedgerEntry;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

@Service
public class ExcelExportService {

    public byte[] generateDefaultersListExcel(List<DefaulterReportResponse> defaulters) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Defaulters List");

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
                row.createCell(1).setCellValue(defaulter.getTotalDuePaise() / 100.0);
                row.createCell(2).setCellValue(defaulter.getUnpaidBillsCount());
                row.createCell(3).setCellValue("Pending since last month"); // Dummy note
            }

            // Auto-size columns
            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    public byte[] generateLedgerExcel(List<LedgerEntry> entries) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Ledger Entries");

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.BLUE.getIndex());

            CellStyle headerCellStyle = workbook.createCellStyle();
            headerCellStyle.setFont(headerFont);

            Row headerRow = sheet.createRow(0);

            String[] columns = {"Date", "Account Type", "Entry Type", "Amount", "Description", "Ref Type"};
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerCellStyle);
            }

            int rowIdx = 1;
            for (LedgerEntry entry : entries) {
                Row row = sheet.createRow(rowIdx++);

                row.createCell(0).setCellValue(entry.getCreatedAt().toString());
                row.createCell(1).setCellValue(entry.getAccountType());
                row.createCell(2).setCellValue(entry.getEntryType());
                row.createCell(3).setCellValue(entry.getAmountPaise() / 100.0);
                row.createCell(4).setCellValue(entry.getDescription());
                row.createCell(5).setCellValue(entry.getReferenceType());
            }

            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }

    public byte[] generateCollectionReportExcel(List<CollectionReportResponse> collections) throws IOException {
        try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet("Collection Report");

            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.BLUE.getIndex());

            CellStyle headerCellStyle = workbook.createCellStyle();
            headerCellStyle.setFont(headerFont);

            Row headerRow = sheet.createRow(0);

            String[] columns = {"Flat Code", "Total Collected", "Payments Count", "Last Payment Date", "Flagged (needs review)"};
            for (int i = 0; i < columns.length; i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(columns[i]);
                cell.setCellStyle(headerCellStyle);
            }

            int rowIdx = 1;
            for (CollectionReportResponse collection : collections) {
                Row row = sheet.createRow(rowIdx++);

                row.createCell(0).setCellValue(collection.getFlatCode());
                row.createCell(1).setCellValue(collection.getTotalCollectedPaise() / 100.0);
                row.createCell(2).setCellValue(collection.getPaymentsCount());
                row.createCell(3).setCellValue(collection.getLastPaymentDate() != null ? collection.getLastPaymentDate().toString() : "N/A");
                row.createCell(4).setCellValue(collection.getFlaggedPaise() == null ? 0.0 : collection.getFlaggedPaise() / 100.0);
            }

            for (int i = 0; i < columns.length; i++) {
                sheet.autoSizeColumn(i);
            }

            workbook.write(out);
            return out.toByteArray();
        }
    }
}
