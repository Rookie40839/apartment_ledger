package com.apartmentledger.operations.email;

import com.apartmentledger.common.Emails;
import com.apartmentledger.operations.service.EmailAttachment;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * L3: Brevo's transactional API (POST /smtp/email, header api-key). Brevo has no Java SDK, so this is Spring's
 * RestClient. One retry after a pause on 429, 5xx or a network error; a 400 is never retried.
 */
@Slf4j
public class BrevoEmailSender implements EmailSender {

    private final RestClient client;
    private final ObjectMapper json;
    private final Map<String, String> sender;
    private final String replyTo;
    private final Duration retryAfter;

    /** {@code http} already carries the base URL and timeouts; the key goes on every request as a default header. */
    public BrevoEmailSender(RestClient.Builder http, String apiKey, String fromAddress, String fromName, String replyTo,
                            Duration retryAfter, ObjectMapper json) {
        this.client = http.defaultHeader("api-key", apiKey).build();
        this.json = json;
        this.sender = Map.of("email", requireFromAddress(fromAddress), "name", fromName == null || fromName.isBlank() ? "ApartmentLedger" : fromName);
        this.replyTo = replyTo == null || replyTo.isBlank() ? null : requireHeaderSafe(replyTo);
        this.retryAfter = retryAfter;
    }

    @Override
    public void send(EmailMessage m) {
        Map<String, Object> body = body(m);
        try {
            post(body, m);
        } catch (EmailSendException e) {
            if (!retryable(e.status())) throw e;
            log.warn("Email to {} failed ({}); trying once more", Emails.mask(m.to()), e.getMessage());
            pause();
            post(body, m);
        }
    }

    Map<String, Object> body(EmailMessage m) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sender", sender);
        body.put("to", List.of(Map.of("email", requireHeaderSafe(m.to()))));
        body.put("subject", m.subject());
        body.put("htmlContent", m.html());
        if (m.text() != null) body.put("textContent", m.text());
        if (replyTo != null) body.put("replyTo", Map.of("email", replyTo));
        if (!m.attachments().isEmpty()) {
            List<Map<String, String>> files = new ArrayList<>();
            for (EmailAttachment a : m.attachments()) {
                files.add(Map.of("name", safeFilename(a.filename()), "content", Base64.getEncoder().encodeToString(a.data())));
            }
            body.put("attachment", files);
        }
        List<String> tags = new ArrayList<>();
        tags.add(m.category().name());
        if (m.type() != null) tags.add(m.type());
        body.put("tags", tags);
        return body;
    }

    private void post(Map<String, Object> body, EmailMessage m) {
        try {
            JsonNode answer = client.post().uri("/smtp/email").contentType(MediaType.APPLICATION_JSON).body(body)
                    .retrieve().body(JsonNode.class);
            String id = answer == null ? null : answer.path("messageId").asText(null);
            log.info("Email sent to {} ({}, {}): Brevo messageId {}", Emails.mask(m.to()), m.category(), m.type(), id);
        } catch (RestClientResponseException e) {
            throw new EmailSendException(e.getStatusCode().value(), code(e.getResponseBodyAsString()), null);
        } catch (ResourceAccessException e) {
            throw new EmailSendException(0, "io_error", null);
        }
    }

    /** Brevo's error code ("invalid_parameter"); never the rest of the answer, which can echo what was sent. */
    private String code(String response) {
        try {
            String code = json.readTree(response).path("code").asText(null);
            return code != null && code.matches("[a-z_]{1,40}") ? code : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean retryable(int status) {
        return status == 0 || status == 429 || status >= 500;
    }

    private void pause() {
        try {
            Thread.sleep(retryAfter.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    static String safeFilename(String name) {
        String cleaned = name == null ? "" : name.replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isEmpty() ? "attachment" : cleaned;
    }

    /**
     * F1: the sender must be a real address, or Brevo refuses every email. Checked when the app starts, in every
     * profile, and the message names the setting to fix.
     */
    static String requireFromAddress(String value) {
        String v = value == null ? "" : value.trim();
        if (v.indexOf('\r') >= 0 || v.indexOf('\n') >= 0 || !v.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new IllegalArgumentException("Email is not set up: EMAIL_FROM_ADDRESS is missing or not a valid email"
                    + " address. Set it to the sender you added in Brevo, for example no-reply@yourdomain.com.");
        }
        return v;
    }

    /** A CR or LF in an address could add headers to the mail. */
    static String requireHeaderSafe(String value) {
        if (value == null || value.isBlank() || value.indexOf('\r') >= 0 || value.indexOf('\n') >= 0) {
            throw new IllegalArgumentException("Invalid email address");
        }
        return value.trim();
    }
}
