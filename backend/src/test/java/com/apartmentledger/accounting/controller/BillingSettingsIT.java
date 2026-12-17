package com.apartmentledger.accounting.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.common.AppTime;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** W1: what the server accepts as billing settings, and when late fees start. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class BillingSettingsIT extends PostgresRedisIT {

    private static final String URL = "/api/v1/admin/settings/billing";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;

    private String bearer(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
    }

    private ResultActions save(Tenant t, String maintenance, String day, String type, String fee, String from) throws Exception {
        return mockMvc.perform(post(URL).header("Authorization", bearer(t)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"defaultMaintenancePaise\":" + maintenance + ",\"dueDayOfMonth\":" + day + ",\"lateFeeType\":" + type
                        + ",\"lateFeeValuePaise\":" + fee + ",\"lateFeeEffectiveFrom\":" + from + "}"));
    }

    private void refused(Tenant t, String maintenance, String day, String type, String fee, String message) throws Exception {
        save(t, maintenance, day, type, fee, "null").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString(message)));
    }

    @Test
    void badSettingsAreRefusedWithAMessageForTheField() throws Exception {
        Tenant t = fixtures.tenant();
        for (String bad : new String[] {"null", "0", "-1"}) refused(t, bad, "10", "\"FLAT\"", "null", "maintenance amount");
        for (String bad : new String[] {"null", "0", "29", "40"}) refused(t, "250000", bad, "\"FLAT\"", "null", "1 to 28");
        for (String bad : new String[] {"null", "\"DAILY\""}) refused(t, "250000", "10", bad, "null", "FLAT or PERCENTAGE");
        refused(t, "250000", "10", "\"FLAT\"", "-1", "negative");
        refused(t, "250000", "10", "\"PERCENTAGE\"", "10001", "100%");
        mockMvc.perform(get(URL).header("Authorization", bearer(t))).andExpect(jsonPath("$.id").value(nullValue()));

        save(t, "250000", "28", "\"PERCENTAGE\"", "10000", "null").andExpect(status().isOk());
    }

    @Test
    void turningLateFeesOnStartsThemToday_andTheDateIsNotLostLater() throws Exception {
        Tenant t = fixtures.tenant();
        String today = AppTime.today().toString();
        for (String none : new String[] {"null", "0"}) {
            save(t, "250000", "10", "\"FLAT\"", none, "null").andExpect(status().isOk())
                    .andExpect(jsonPath("$.lateFeeEffectiveFrom").value(nullValue()))
                    .andExpect(jsonPath("$.message").value(nullValue()));
        }
        save(t, "250000", "10", "\"FLAT\"", "5000", "null").andExpect(status().isOk())
                .andExpect(jsonPath("$.lateFeeEffectiveFrom").value(today))
                .andExpect(jsonPath("$.message").value(containsString("start today")));
        save(t, "250000", "10", "\"FLAT\"", "6000", "\"2026-01-01\"").andExpect(status().isOk())
                .andExpect(jsonPath("$.lateFeeEffectiveFrom").value("2026-01-01"))
                .andExpect(jsonPath("$.message").value(nullValue()));
        // An older client that does not send the date.
        save(t, "250000", "10", "\"FLAT\"", "7000", "null").andExpect(status().isOk())
                .andExpect(jsonPath("$.lateFeeEffectiveFrom").value("2026-01-01"))
                .andExpect(jsonPath("$.message").value(containsString("1 Jan 2026")));
    }
}
