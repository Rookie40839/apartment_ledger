package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.entity.LedgerEntry;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.repository.LedgerEntryRepository;
import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** L2: the receipt of a UTR part says how much of the same transfer went to the flat's credit. */
class PdfReceiptCreditTest {

    private static Payment part(UUID submissionId) {
        Payment p = new Payment();
        p.setId(UUID.randomUUID());
        p.setSubmissionId(submissionId);
        p.setAmountPaise(300_000L);
        p.setPaymentDate(LocalDate.of(2026, 12, 10));
        p.setPaymentMethod("UPI");
        p.setReferenceId("412345678901");
        p.setStatus("CONFIRMED");
        return p;
    }

    private static LedgerEntry entry(String account, String side, long paise) {
        LedgerEntry e = new LedgerEntry();
        e.setAccountType(account);
        e.setEntryType(side);
        e.setAmountPaise(paise);
        return e;
    }

    private static String text(byte[] pdf) throws Exception {
        return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1);
    }

    @Test
    void theReceiptSaysWhoseItIs_forWhichMonth_andInWhichCurrency() throws Exception {
        Payment payment = part(null);
        payment.setSocietyId(UUID.randomUUID());
        payment.setAmountPaise(12_345_600L);
        com.apartmentledger.accounting.entity.Bill bill = new com.apartmentledger.accounting.entity.Bill();
        bill.setBillType("MAINTENANCE");
        bill.setAptCode("GRN001");
        bill.setBillingMonth(LocalDate.of(2026, 11, 1));
        var societies = mock(com.apartmentledger.auth.repository.SocietyRepository.class);
        when(societies.findById(payment.getSocietyId())).thenReturn(java.util.Optional.of(
                com.apartmentledger.auth.entity.Society.builder().name("Green Heights").build()));
        PdfReceiptService receipts = new PdfReceiptService();
        ReflectionTestUtils.setField(receipts, "societyRepository", societies);

        String text = text(receipts.generateReceipt(payment, bill));

        assertTrue(text.contains("Green Heights"), text);
        assertTrue(text.contains("November 2026"), text);
        assertTrue(text.contains("Rs. 1,23,456.00"), text);
    }

    @Test
    void theReceiptNamesTheCreditOfItsTransfer() throws Exception {
        UUID submission = UUID.randomUUID();
        LedgerEntryRepository ledger = mock(LedgerEntryRepository.class);
        when(ledger.findByReferenceTypeAndReferenceId("PAYMENT_SUBMISSION", submission)).thenReturn(List.of(
                entry("BANK", "DEBIT", 50_000L), entry("RESIDENT_ADVANCE", "CREDIT", 50_000L)));
        PdfReceiptService receipts = new PdfReceiptService();
        ReflectionTestUtils.setField(receipts, "ledgerEntryRepository", ledger);

        assertTrue(text(receipts.generateReceipt(part(submission), null)).contains("Rs. 500.00 of this transfer was kept as credit"));
        assertFalse(text(receipts.generateReceipt(part(UUID.randomUUID()), null)).contains("kept as credit"));
        assertFalse(text(new PdfReceiptService().generateReceipt(part(submission), null)).contains("kept as credit"));
    }
}
