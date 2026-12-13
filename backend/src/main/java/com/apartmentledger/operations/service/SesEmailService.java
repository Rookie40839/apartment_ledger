package com.apartmentledger.operations.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.services.ses.SesClient;
import software.amazon.awssdk.services.ses.model.*;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class SesEmailService {

    private static final String CRLF = "\r\n";

    private final Optional<SesClient> sesClient;

    @Value("${app.aws.ses.from-email}")
    private String fromEmail;

    public void sendEmail(String toEmail, String subject, String htmlBody) {
        if (sesClient.isEmpty()) {
            log.warn("AWS SES is disabled. Mock sending email to {}: {}", toEmail, subject);
            return;
        }

        try {
            SendEmailRequest request = SendEmailRequest.builder()
                    .source(fromEmail)
                    .destination(Destination.builder().toAddresses(toEmail).build())
                    .message(Message.builder()
                            .subject(Content.builder().data(subject).charset("UTF-8").build())
                            .body(Body.builder()
                                    .html(Content.builder().data(htmlBody).charset("UTF-8").build())
                                    .build())
                            .build())
                    .build();

            sesClient.get().sendEmail(request);
            log.info("Email sent to {}", toEmail);
        } catch (SesException e) {
            log.error("Failed to send email to {}", toEmail, e);
            throw new RuntimeException("Email sending failed", e);
        }
    }

    /** An HTML email with one file attached, sent as a raw MIME message (SES SendRawEmail). */
    public void sendEmailWithAttachment(String toEmail, String subject, String htmlBody, EmailAttachment attachment) {
        if (attachment == null) {
            sendEmail(toEmail, subject, htmlBody);
            return;
        }
        if (sesClient.isEmpty()) {
            log.warn("AWS SES is disabled. Mock sending email to {}: {} (attachment {})",
                    toEmail, subject, attachment.filename());
            return;
        }
        String boundary = "=_al_" + UUID.randomUUID().toString().replace("-", "");
        byte[] raw = buildRawMessage(fromEmail, toEmail, subject, htmlBody, attachment, boundary);
        try {
            sesClient.get().sendRawEmail(SendRawEmailRequest.builder()
                    .source(fromEmail)
                    .destinations(toEmail)
                    .rawMessage(RawMessage.builder().data(SdkBytes.fromByteArray(raw)).build())
                    .build());
            log.info("Email with attachment sent to {}", toEmail);
        } catch (SesException e) {
            log.error("Failed to send email to {}", toEmail, e);
            throw new RuntimeException("Email sending failed", e);
        }
    }

    /** multipart/mixed: a base64 HTML part, then the base64 attachment. Lines end in CRLF. */
    static byte[] buildRawMessage(String from, String to, String subject, String htmlBody,
                                  EmailAttachment attachment, String boundary) {
        requireHeaderSafe(from);
        requireHeaderSafe(to);
        String filename = safeFilename(attachment.filename());
        String contentType = attachment.contentType().replaceAll("[^A-Za-z0-9/.+-]", "");
        Base64.Encoder mime = Base64.getMimeEncoder(76, CRLF.getBytes(StandardCharsets.US_ASCII));

        StringBuilder m = new StringBuilder();
        m.append("From: ").append(from).append(CRLF);
        m.append("To: ").append(to).append(CRLF);
        m.append("Subject: ").append(encodedWord(subject)).append(CRLF);
        m.append("MIME-Version: 1.0").append(CRLF);
        m.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append('"').append(CRLF);
        m.append(CRLF);
        m.append("--").append(boundary).append(CRLF);
        m.append("Content-Type: text/html; charset=UTF-8").append(CRLF);
        m.append("Content-Transfer-Encoding: base64").append(CRLF);
        m.append(CRLF);
        m.append(mime.encodeToString(htmlBody.getBytes(StandardCharsets.UTF_8))).append(CRLF);
        m.append("--").append(boundary).append(CRLF);
        m.append("Content-Type: ").append(contentType).append("; name=\"").append(filename).append('"').append(CRLF);
        m.append("Content-Disposition: attachment; filename=\"").append(filename).append('"').append(CRLF);
        m.append("Content-Transfer-Encoding: base64").append(CRLF);
        m.append(CRLF);
        m.append(mime.encodeToString(attachment.data())).append(CRLF);
        m.append("--").append(boundary).append("--").append(CRLF);
        return m.toString().getBytes(StandardCharsets.US_ASCII);
    }

    /** RFC 2047 encoded word, so any UTF-8 subject is safe in a header. */
    private static String encodedWord(String text) {
        return "=?UTF-8?B?" + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)) + "?=";
    }

    private static String safeFilename(String name) {
        String cleaned = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "attachment" : cleaned;
    }

    /** A CR or LF in an address would let it inject extra headers. */
    private static void requireHeaderSafe(String value) {
        if (value == null || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid email header value");
        }
    }
}
