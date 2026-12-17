package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.BalanceSheetResponse;
import com.apartmentledger.accounting.dto.CollectionReportResponse;
import com.apartmentledger.accounting.dto.DefaulterReportResponse;
import com.apartmentledger.accounting.dto.ExpenseReportResponse;
import com.apartmentledger.accounting.dto.FlatLedgerEntryDto;
import com.apartmentledger.accounting.dto.ProfitAndLossResponse;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.IndianFormat;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;

/**
 * CS-005 / RES-04: PDF versions of the reports, with the same PDF library as the payment receipt
 * (OpenPDF). Amounts are rupees from paise with Indian grouping; dates are IST. Every table that
 * has amounts ends with a "Total" row equal to the JSON report's total.
 */
@Service
public class ReportPdfService {

    private static final Font TITLE = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
    private static final Font SUBTITLE = FontFactory.getFont(FontFactory.HELVETICA, 10, Color.DARK_GRAY);
    private static final Font SECTION = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 12);
    private static final Font HEAD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Font BODY = FontFactory.getFont(FontFactory.HELVETICA, 9);
    private static final Font BOLD = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9);
    private static final Color HEAD_FILL = new Color(235, 238, 245);

    /** The body of one report, written into an open document. */
    @FunctionalInterface
    private interface Body {
        void write(Document document) throws DocumentException;
    }

    private byte[] render(String title, String societyName, String scope, Body body) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(document, out);
            document.open();
            document.add(new Paragraph(title, TITLE));
            document.add(new Paragraph(societyName == null ? "" : societyName, SUBTITLE));
            if (scope != null && !scope.isBlank()) {
                document.add(new Paragraph(scope, SUBTITLE));
            }
            document.add(new Paragraph("Generated " + IndianFormat.dateTime(AppTime.now()) + ". Amounts in rupees.", SUBTITLE));
            document.add(new Paragraph(" "));
            body.write(document);
            document.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("Could not create the " + title + " PDF", e);
        }
    }

    private static PdfPTable table(float[] widths, String... headers) {
        PdfPTable table = new PdfPTable(widths);
        table.setWidthPercentage(100);
        table.setHeaderRows(1);
        for (String header : headers) {
            PdfPCell cell = new PdfPCell(new Phrase(header, HEAD));
            cell.setBackgroundColor(HEAD_FILL);
            cell.setPadding(4);
            table.addCell(cell);
        }
        return table;
    }

    private static void text(PdfPTable table, String value, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, font));
        cell.setPadding(4);
        table.addCell(cell);
    }

    private static void money(PdfPTable table, long paise, Font font) {
        PdfPCell cell = new PdfPCell(new Phrase(IndianFormat.amount(paise), font));
        cell.setHorizontalAlignment(Element.ALIGN_RIGHT);
        cell.setPadding(4);
        table.addCell(cell);
    }

    private static void blank(PdfPTable table, int count) {
        for (int i = 0; i < count; i++) {
            text(table, "", BODY);
        }
    }

    public byte[] collections(String societyName, String scope, List<CollectionReportResponse> rows) {
        return render("Collection report", societyName, scope, document -> {
            PdfPTable table = table(new float[]{2, 3, 3, 2, 3, 3, 4, 4}, "Flat", "Collected", "Paid from credit", "Payments", "Last payment", "Flagged",
                    "Entered by", "Confirmed by");
            long total = 0;
            long fromCredit = 0;
            long flagged = 0;
            int count = 0;
            for (CollectionReportResponse row : rows) {
                long collected = row.getTotalCollectedPaise() == null ? 0 : row.getTotalCollectedPaise();
                long flaggedRow = row.getFlaggedPaise() == null ? 0 : row.getFlaggedPaise();
                int payments = row.getPaymentsCount() == null ? 0 : row.getPaymentsCount();
                text(table, row.getFlatCode(), BODY);
                money(table, collected, BODY);
                money(table, row.getPaidFromCreditPaise(), BODY);
                text(table, String.valueOf(payments), BODY);
                text(table, IndianFormat.date(row.getLastPaymentDate()), BODY);
                money(table, flaggedRow, BODY);
                text(table, String.join(", ", row.getEnteredBy()), BODY);
                text(table, String.join(", ", row.getConfirmedBy()), BODY);
                total += collected;
                fromCredit += row.getPaidFromCreditPaise();
                flagged += flaggedRow;
                count += payments;
            }
            text(table, "Total", BOLD);
            money(table, total, BOLD);
            money(table, fromCredit, BOLD);
            text(table, String.valueOf(count), BOLD);
            blank(table, 1);
            money(table, flagged, BOLD);
            blank(table, 2);
            document.add(table);
        });
    }

    public byte[] defaulters(String societyName, String scope, List<DefaulterReportResponse> rows) {
        return render("Defaulters report", societyName, scope, document -> {
            PdfPTable table = table(new float[]{4, 4, 3}, "Flat", "Overdue amount", "Unpaid bills");
            long total = 0;
            int bills = 0;
            for (DefaulterReportResponse row : rows) {
                long due = row.getTotalDuePaise() == null ? 0 : row.getTotalDuePaise();
                int unpaid = row.getUnpaidBillsCount() == null ? 0 : row.getUnpaidBillsCount();
                text(table, row.getFlatCode(), BODY);
                money(table, due, BODY);
                text(table, String.valueOf(unpaid), BODY);
                total += due;
                bills += unpaid;
            }
            text(table, "Total", BOLD);
            money(table, total, BOLD);
            text(table, String.valueOf(bills), BOLD);
            document.add(table);
        });
    }

    public byte[] expenses(String societyName, String scope, ExpenseReportResponse report) {
        String period = IndianFormat.date(report.from()) + " to " + IndianFormat.date(report.to());
        return render("Expense report", societyName, join(period, scope), document -> {
            for (ExpenseReportResponse.CategoryTotal group : report.categories()) {
                document.add(new Paragraph(group.categoryName(), SECTION));
                PdfPTable table = table(new float[]{2.2f, 3, 5, 2.8f}, "Date", "Vendor", "Description", "Amount");
                for (ExpenseReportResponse.Item item : group.items()) {
                    text(table, IndianFormat.date(item.expenseDate()), BODY);
                    text(table, item.vendor(), BODY);
                    text(table, item.description(), BODY);
                    money(table, item.amountPaise(), BODY);
                }
                text(table, "Subtotal", BOLD);
                blank(table, 2);
                money(table, group.totalPaise(), BOLD);
                document.add(table);
                document.add(new Paragraph(" "));
            }
            PdfPTable total = table(new float[]{10.2f, 2.8f}, "All categories (" + report.expenseCount() + " expenses)", "");
            text(total, "Total", BOLD);
            money(total, report.totalPaise(), BOLD);
            document.add(total);
        });
    }

    public byte[] profitAndLoss(String societyName, ProfitAndLossResponse report) {
        String period = IndianFormat.date(report.from()) + " to " + IndianFormat.date(report.to());
        return render("Income and expenditure", societyName, period, document -> {
            PdfPTable table = table(new float[]{7, 3}, "Account", "Amount");
            section(table, "Income", report.incomeBreakdownPaise(), "Total income", report.totalIncomePaise());
            section(table, "Expenditure", report.expenseBreakdownPaise(), "Total expenditure", report.totalExpensePaise());
            text(table, report.netSurplusPaise() >= 0 ? "Net surplus" : "Net deficit", BOLD);
            money(table, report.netSurplusPaise(), BOLD);
            document.add(table);
            document.add(new Paragraph(report.basis(), BODY));
        });
    }

    public byte[] balanceSheet(String societyName, BalanceSheetResponse report) {
        return render("Balance sheet", societyName, "As of " + IndianFormat.date(AppTime.today()), document -> {
            PdfPTable table = table(new float[]{7, 3}, "Account", "Amount");
            section(table, "Assets", report.assetsPaise(), "Total assets", report.totalAssetsPaise());
            section(table, "Liabilities and funds", report.liabilitiesAndEquityPaise(),
                    "Total liabilities and funds", report.totalLiabilitiesAndEquityPaise());
            document.add(table);
            if (!report.balanced()) {
                document.add(new Paragraph("The two sides do not balance. Check the ledger before relying on this report.", BOLD));
            }
        });
    }

    /** RES-04: one flat's statement: bills (debits), payments and credits, running balance. */
    public byte[] flatLedger(String societyName, String flatLabel, List<FlatLedgerEntryDto> entries) {
        return render("Account statement", societyName, "Flat " + flatLabel, document -> {
            PdfPTable table = table(new float[]{2.4f, 5, 2.2f, 2.2f, 2.4f}, "Date", "Description", "Debit", "Credit", "Balance");
            long debits = 0;
            long credits = 0;
            for (FlatLedgerEntryDto entry : entries) {
                text(table, IndianFormat.date(entry.date()), BODY);
                text(table, entry.description(), BODY);
                money(table, entry.debitPaise(), BODY);
                money(table, entry.creditPaise(), BODY);
                money(table, entry.runningBalancePaise(), BODY);
                debits += entry.debitPaise();
                credits += entry.creditPaise();
            }
            text(table, "Total", BOLD);
            blank(table, 1);
            money(table, debits, BOLD);
            money(table, credits, BOLD);
            money(table, debits - credits, BOLD);
            document.add(table);
            long advance = entries.isEmpty() ? 0 : entries.get(entries.size() - 1).advanceBalancePaise();
            document.add(new Paragraph(" "));
            document.add(new Paragraph("Balance due: " + IndianFormat.rupees(debits - credits)
                    + "    Advance credit: " + IndianFormat.rupees(advance), BOLD));
        });
    }

    private static void section(PdfPTable table, String heading, Map<String, Long> lines, String totalLabel, long total) {
        text(table, heading, BOLD);
        blank(table, 1);
        if (lines != null) {
            lines.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(line -> {
                text(table, "    " + label(line.getKey()), BODY);
                money(table, line.getValue() == null ? 0 : line.getValue(), BODY);
            });
        }
        text(table, totalLabel, BOLD);
        money(table, total, BOLD);
    }

    /** MAINTENANCE_INCOME becomes "Maintenance income". */
    static String label(String account) {
        if (account == null || account.isBlank()) {
            return "";
        }
        if (LedgerAccounts.WRITE_OFF.equals(account)) {
            return "Dues written off";
        }
        String words = account.replace('_', ' ').toLowerCase(java.util.Locale.ROOT);
        return Character.toUpperCase(words.charAt(0)) + words.substring(1);
    }

    private static String join(String first, String second) {
        return second == null || second.isBlank() ? first : first + ". " + second;
    }
}
