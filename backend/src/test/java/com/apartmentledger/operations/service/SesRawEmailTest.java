package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class SesRawEmailTest {

    private static final byte[] PDF = "%PDF-1.4 fake receipt".getBytes(StandardCharsets.US_ASCII);

    @Test
    void buildsAMultipartMessageWithTheHtmlAndTheAttachment() {
        String raw = new String(SesEmailService.buildRawMessage("no-reply@x.in", "res@x.in", "Payment Received ₹",
                "<p>Hi</p>", new EmailAttachment("receipt-1.pdf", "application/pdf", PDF), "B1"),
                StandardCharsets.US_ASCII);

        assertTrue(raw.contains("Content-Type: multipart/mixed; boundary=\"B1\"\r\n"));
        assertTrue(raw.contains("Subject: =?UTF-8?B?"), "non-ASCII subject is encoded");
        assertTrue(raw.contains("Content-Disposition: attachment; filename=\"receipt-1.pdf\""));
        assertTrue(raw.endsWith("--B1--\r\n"));
        String attachmentPart = raw.substring(raw.indexOf("filename=\"receipt-1.pdf\""));
        String encoded = attachmentPart.substring(attachmentPart.indexOf("\r\n\r\n") + 4, attachmentPart.indexOf("\r\n--B1--"));
        assertArrayEquals(PDF, Base64.getMimeDecoder().decode(encoded));
    }

    @Test
    void refusesHeaderInjectionAndCleansTheFilename() {
        assertThrows(IllegalArgumentException.class, () -> SesEmailService.buildRawMessage("a@x.in",
                "b@x.in\r\nBcc: evil@x.in", "s", "h", new EmailAttachment("r.pdf", "application/pdf", PDF), "B"));
        String raw = new String(SesEmailService.buildRawMessage("a@x.in", "b@x.in", "s", "h",
                new EmailAttachment("../\"x\".pdf", "application/pdf", PDF), "B"), StandardCharsets.US_ASCII);
        assertTrue(raw.contains("filename=\"..__x_.pdf\""), raw);
    }
}
