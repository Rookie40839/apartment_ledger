package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.entity.Bill;
import com.apartmentledger.accounting.entity.Payment;
import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.Paragraph;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.common.IndianFormat;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Slf4j
@Service
public class PdfReceiptService {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    /** L2: to say how much of the same transfer went to the flat's credit. Absent in plain unit tests. */
    @Autowired(required = false)
    private LedgerEntryRepository ledgerEntryRepository;

    /** Whose receipt it is. Absent in plain unit tests. */
    @Autowired(required = false)
    private SocietyRepository societyRepository;

    private String societyName(Payment payment) {
        if (societyRepository == null || payment.getSocietyId() == null) return "";
        return societyRepository.findById(payment.getSocietyId()).map(Society::getName).orElse("");
    }

    /** What the confirm of this payment's UTR put on the flat's credit (L2); 0 for anything else. */
    long keptAsCredit(Payment payment) {
        if (ledgerEntryRepository == null || payment.getSubmissionId() == null) return 0L;
        return ledgerEntryRepository.findByReferenceTypeAndReferenceId(SubmittedPaymentService.CREDIT_REFERENCE,
                        payment.getSubmissionId()).stream()
                .filter(e -> AdvanceService.ACCOUNT.equals(e.getAccountType()) && "CREDIT".equals(e.getEntryType()))
                .mapToLong(com.apartmentledger.accounting.entity.LedgerEntry::getAmountPaise).sum();
    }

    /** A receipt says the society has the money, so only a CONFIRMED payment has one. */
    public static void requireConfirmed(Payment payment) {
        if (!"CONFIRMED".equals(payment.getStatus())) {
            throw new com.apartmentledger.common.exception.BadRequestException(
                    "A receipt is available once the payment is confirmed");
        }
    }

    public byte[] generateReceipt(Payment payment, Bill bill) {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Document document = new Document();
            PdfWriter.getInstance(document, baos);
            
            document.open();
            
            Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 18);
            Paragraph title = new Paragraph("Payment Receipt", titleFont);
            title.setAlignment(Element.ALIGN_CENTER);
            document.add(title);

            String society = societyName(payment);
            if (!society.isEmpty()) {
                Paragraph issuer = new Paragraph(society, FontFactory.getFont(FontFactory.HELVETICA, 12));
                issuer.setAlignment(Element.ALIGN_CENTER);
                document.add(issuer);
            }
            
            document.add(new Paragraph(" "));
            
            PdfPTable table = new PdfPTable(2);
            table.setWidthPercentage(100);
            
            table.addCell("Receipt Number");
            table.addCell(payment.getId().toString());
            
            table.addCell("Payment Date");
            table.addCell(payment.getPaymentDate().toString());
            
            table.addCell("Amount Paid");
            table.addCell(IndianFormat.rupees(payment.getAmountPaise()));
            
            table.addCell("Payment Method");
            table.addCell(payment.getPaymentMethod());
            
            table.addCell("Transaction Ref");
            table.addCell(payment.getReferenceId() != null ? payment.getReferenceId() : "N/A");
            
            table.addCell("Bill Type");
            table.addCell(bill != null ? bill.getBillType() : "N/A");

            table.addCell("Bill Month");
            table.addCell(bill != null && bill.getBillingMonth() != null ? MONTH.format(bill.getBillingMonth()) : "N/A");
            
            table.addCell("Flat / Apt Code");
            table.addCell(bill != null ? bill.getAptCode() : "N/A");
            
            document.add(table);

            long credit = keptAsCredit(payment);
            if (credit > 0) {
                document.add(new Paragraph(" "));
                document.add(new Paragraph(String.format("Rs. %d.%02d of this transfer was kept as credit for the flat. "
                        + "It pays the flat's bills, oldest first.", credit / 100, credit % 100),
                        FontFactory.getFont(FontFactory.HELVETICA, 11)));
            }

            document.add(new Paragraph(" "));
            Paragraph footer = new Paragraph("Thank you for your payment!", FontFactory.getFont(FontFactory.HELVETICA, 10));
            footer.setAlignment(Element.ALIGN_CENTER);
            document.add(footer);
            
            document.close();
            
            return baos.toByteArray();
        } catch (Exception e) {
            log.error("Error generating PDF receipt", e);
            throw new RuntimeException("Failed to generate PDF receipt", e);
        }
    }
}
