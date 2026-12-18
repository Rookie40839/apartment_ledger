package com.apartmentledger.operations.email;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.ExpectedCount.times;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

import com.apartmentledger.operations.service.EmailAttachment;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/** L3: what goes to Brevo, and what happens when Brevo says no. MockRestServiceServer, no network. */
@ExtendWith(OutputCaptureExtension.class)
class BrevoEmailSenderTest {

    private static final String KEY = "xkeysib-test-not-a-real-key-0123456789";
    private static final String URL = "https://brevo.test/v3/smtp/email";
    private static final String OK = "{\"messageId\":\"<202612180000.1@smtp-relay.mailin.fr>\"}";

    private MockRestServiceServer brevo;
    private BrevoEmailSender sender;

    @BeforeEach
    void setUp() {
        RestClient.Builder http = RestClient.builder().baseUrl("https://brevo.test/v3");
        brevo = MockRestServiceServer.bindTo(http).build();
        sender = new BrevoEmailSender(http, KEY, "no-reply@society.test", null, "committee@society.test",
                Duration.ZERO, new ObjectMapper());
    }

    private static EmailMessage otp() {
        return EmailMessage.of(EmailCategory.CRITICAL, "otp", "resident@example.test", "Your code", "<p>123456</p>")
                .withText("Your code is 123456");
    }

    @Test
    void postsTheDocumentedJsonWithTheKeyHeader(CapturedOutput out) {
        brevo.expect(once(), requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", KEY))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.sender.email").value("no-reply@society.test"))
                .andExpect(jsonPath("$.sender.name").value("ApartmentLedger"))
                .andExpect(jsonPath("$.to[0].email").value("resident@example.test"))
                .andExpect(jsonPath("$.to.length()").value(1))
                .andExpect(jsonPath("$.subject").value("Your code"))
                .andExpect(jsonPath("$.htmlContent").value("<p>123456</p>"))
                .andExpect(jsonPath("$.textContent").value("Your code is 123456"))
                .andExpect(jsonPath("$.replyTo.email").value("committee@society.test"))
                .andExpect(jsonPath("$.tags[0]").value("CRITICAL"))
                .andExpect(jsonPath("$.tags[1]").value("otp"))
                .andExpect(jsonPath("$.attachment").doesNotExist())
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(OK));

        sender.send(otp());

        brevo.verify();
        assertTrue(out.getAll().contains("Email sent to r***@example.test (CRITICAL, otp): Brevo messageId"), out.getAll());
        assertFalse(out.getAll().contains("resident@example.test"), "full address logged");
        assertFalse(out.getAll().contains("123456"), "OTP logged");
        assertFalse(out.getAll().contains(KEY), "key logged");
    }

    @Test
    void sendsAttachmentsAsBase64WithASafeName() {
        byte[] pdf = "%PDF-1.4 receipt".getBytes(StandardCharsets.US_ASCII);
        brevo.expect(once(), requestTo(URL))
                .andExpect(jsonPath("$.attachment[0].name").value("receipt_..__evil.pdf"))
                .andExpect(jsonPath("$.attachment[0].content").value(Base64.getEncoder().encodeToString(pdf)))
                .andExpect(jsonPath("$.tags[0]").value("NORMAL"))
                .andExpect(jsonPath("$.tags[1]").value("payment_received"))
                .andExpect(jsonPath("$.textContent").doesNotExist())
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(OK));

        sender.send(EmailMessage.of(EmailCategory.NORMAL, "payment_received", "r@example.test", "Payment Received", "<p>x</p>")
                .withAttachment(new EmailAttachment("receipt/../ evil.pdf", "application/pdf", pdf)));

        brevo.verify();
    }

    @Test
    void retriesOnceOn429ThenSucceeds() {
        brevo.expect(once(), requestTo(URL)).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        brevo.expect(once(), requestTo(URL))
                .andRespond(withStatus(HttpStatus.CREATED).contentType(MediaType.APPLICATION_JSON).body(OK));

        sender.send(otp());

        brevo.verify();
    }

    @Test
    void retriesOnceOn503ThenGivesUpWithTheStatus() {
        brevo.expect(times(2), requestTo(URL)).andRespond(withServiceUnavailable());

        EmailSendException e = assertThrows(EmailSendException.class, () -> sender.send(otp()));

        brevo.verify();
        assertEquals(503, e.status());
    }

    @Test
    void neverRetriesA400AndKeepsOnlyBrevosCode(CapturedOutput out) {
        brevo.expect(once(), requestTo(URL)).andRespond(withBadRequest().contentType(MediaType.APPLICATION_JSON)
                .body("{\"code\":\"invalid_parameter\",\"message\":\"email resident@example.test is not valid\"}"));

        EmailSendException e = assertThrows(EmailSendException.class, () -> sender.send(otp()));

        brevo.verify();
        assertEquals(400, e.status());
        assertEquals("invalid_parameter", e.code());
        assertEquals("Email not sent (HTTP 400, invalid_parameter)", e.getMessage());
        assertNull(e.getCause(), "no cause that carries the request or the answer");
        assertFalse(e.getMessage().contains(KEY));
        assertFalse(out.getAll().contains(KEY));
    }

    @Test
    void theKeyIsInNoMessageOrLogLineWhenEverythingFails(CapturedOutput out) {
        brevo.expect(times(2), requestTo(URL)).andRespond(withUnauthorizedRequest()
                .body("{\"code\":\"unauthorized\",\"message\":\"Key not found: " + KEY + "\"}"));

        EmailSendException e = assertThrows(EmailSendException.class, () -> sender.send(otp()));

        assertEquals(401, e.status());
        assertFalse(e.toString().contains(KEY));
        assertFalse(out.getAll().contains(KEY));
    }

    /** F1: in every profile, a missing or bad sender stops the app at startup, naming the setting. */
    @Test
    void aMissingOrInvalidSenderFailsAtStartupNamingTheSetting() {
        for (String bad : new String[] {null, "", "  ", "no-reply", "no-reply@", "@society.test", "a b@society.test"}) {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> new BrevoEmailSender(
                    RestClient.builder(), KEY, bad, null, null, Duration.ZERO, new ObjectMapper()), String.valueOf(bad));
            assertTrue(e.getMessage().contains("EMAIL_FROM_ADDRESS"), e.getMessage());
        }
        IllegalArgumentException fromConfig = assertThrows(IllegalArgumentException.class, () -> new EmailConfig().emailSender(
                "brevo", "http://localhost:1/v3", KEY, "", "ApartmentLedger", "", 300, 60, null, new ObjectMapper()));
        assertTrue(fromConfig.getMessage().contains("EMAIL_FROM_ADDRESS"), fromConfig.getMessage());
        assertDoesNotThrow(() -> new BrevoEmailSender(RestClient.builder(), KEY, " no-reply@society.test ", null, null,
                Duration.ZERO, new ObjectMapper()));
    }

    @Test
    void refusesAddressesThatCouldAddHeaders() {
        assertThrows(IllegalArgumentException.class, () -> sender.send(
                EmailMessage.of(EmailCategory.NORMAL, "x", "a@x.test\r\nBcc: b@x.test", "s", "h")));
        assertThrows(IllegalArgumentException.class, () -> new BrevoEmailSender(RestClient.builder(), KEY,
                "a@x.test\nBcc: b@x.test", null, null, Duration.ZERO, new ObjectMapper()));
        brevo.verify();
    }
}
