package com.apartmentledger.sales;

import static com.apartmentledger.config.rls.TestScopes.asTenant;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailCategory;
import com.apartmentledger.operations.email.EmailMessage;
import com.apartmentledger.operations.email.EmailSendException;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** The website's "Book a demo" form. */
@SpringBootTest(properties = "app.platform-admin-emails=team@example.com")
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class DemoRequestIT extends PostgresRedisIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private DemoRequestRepository repository;
    @MockitoBean private EmailSender emailSender;

    private String adminToken(Tenant t, String... roles) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of(roles), "ADMIN", null);
    }

    /** Each test posts from its own address, so the hourly limit of one never reaches another. */
    private static MockHttpServletRequestBuilder submit(String ip, String society, String mobile, int flats) {
        return post("/api/v1/demo-requests").with(r -> {
            r.setRemoteAddr(ip);
            return r;
        }).contentType(MediaType.APPLICATION_JSON).content("""
                {"name":"Asha <b>Rao</b>","mobile":"%s","societyName":"%s","city":"Hyderabad","flatCount":%d}
                """.formatted(mobile, society, flats));
    }

    @Test
    void aVisitorsRequestIsSaved_emailedAndListedForThePlatformTeamOnly() throws Exception {
        Tenant t = fixtures.tenant();
        String society = "Lake View " + UUID.randomUUID();
        mockMvc.perform(submit("10.9.0.1", society, "9876543210", 120)).andExpect(status().isCreated());

        ArgumentCaptor<EmailMessage> mail = ArgumentCaptor.forClass(EmailMessage.class);
        verify(emailSender).send(mail.capture());
        assertThat(mail.getValue().to()).isEqualTo("team@example.com");
        assertThat(mail.getValue().category()).isEqualTo(EmailCategory.NORMAL);
        assertThat(mail.getValue().html()).contains("9876543210", "120 flats", "&lt;b&gt;").doesNotContain("<b>Rao");

        mockMvc.perform(get("/api/v1/platform/demo-requests")
                        .header("Authorization", adminToken(t, "SUPER_ADMIN", "PLATFORM_ADMIN")))
                .andExpect(status().isOk()).andExpect(jsonPath("$[*].societyName", hasItem(society)));
        mockMvc.perform(get("/api/v1/platform/demo-requests").header("Authorization", adminToken(t, "SUPER_ADMIN")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/platform/demo-requests")).andExpect(status().isUnauthorized());
        // Row level security agrees: inside a society's scope the table looks empty.
        assertThat(asTenant(t.id(), () -> repository.findAll())).isEmpty();
    }

    @Test
    void aFailedEmailDoesNotLoseTheRequest() throws Exception {
        doThrow(new EmailSendException(500, "down", null)).when(emailSender).send(any());
        Tenant t = fixtures.tenant();
        String society = "Hill View " + UUID.randomUUID();
        mockMvc.perform(submit("10.9.0.2", society, "+919876543210", 40)).andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/platform/demo-requests").header("Authorization", adminToken(t, "PLATFORM_ADMIN")))
                .andExpect(jsonPath("$[*].societyName", hasItem(society)));
    }

    @Test
    void badDetailsAreRefused() throws Exception {
        mockMvc.perform(submit("10.9.0.3", "X", "12345", 10)).andExpect(status().isBadRequest());
        mockMvc.perform(submit("10.9.0.3", "X", "9876543210", 0)).andExpect(status().isBadRequest());
        mockMvc.perform(submit("10.9.0.3", " ", "9876543210", 10)).andExpect(status().isBadRequest());
    }

    @Test
    void theSixthRequestInAnHourFromOneAddressIsRefused() throws Exception {
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(submit("10.9.0.4", "Repeat", "9876543210", 10)).andExpect(status().isCreated());
        }
        mockMvc.perform(submit("10.9.0.4", "Repeat", "9876543210", 10)).andExpect(status().isTooManyRequests());
    }
}
