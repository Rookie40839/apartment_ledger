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
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;

@Slf4j
@Service
public class PdfReceiptService {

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
            
            document.add(new Paragraph(" "));
            
            PdfPTable table = new PdfPTable(2);
            table.setWidthPercentage(100);
            
            table.addCell("Receipt Number");
            table.addCell(payment.getId().toString());
            
            table.addCell("Payment Date");
            table.addCell(payment.getPaymentDate().toString());
            
            table.addCell("Amount Paid");
            table.addCell(String.format("₹%.2f", payment.getAmountPaise() / 100.0));
            
            table.addCell("Payment Method");
            table.addCell(payment.getPaymentMethod());
            
            table.addCell("Transaction Ref");
            table.addCell(payment.getReferenceId() != null ? payment.getReferenceId() : "N/A");
            
            table.addCell("Bill Type");
            table.addCell(bill != null ? bill.getBillType() : "N/A");
            
            table.addCell("Flat / Apt Code");
            table.addCell(bill != null ? bill.getAptCode() : "N/A");
            
            document.add(table);
            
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
