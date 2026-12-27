package com.apartmentledger.operations.controller;

import static com.apartmentledger.config.rls.TestScopes.asSystem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.support.ItFixtures;
import com.apartmentledger.support.ItFixtures.Tenant;
import com.apartmentledger.support.PostgresRedisIT;
import com.jayway.jsonpath.JsonPath;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/** A document needs a category, so every society must have some. */
@SpringBootTest
@AutoConfigureMockMvc
@Import(ItFixtures.class)
class DocumentUploadIT extends PostgresRedisIT {

    private static final String DOCUMENTS = "/api/v1/operations/documents";

    @Autowired private MockMvc mockMvc;
    @Autowired private ItFixtures fixtures;
    @Autowired private JwtService jwtService;
    @Autowired private JdbcTemplate jdbc;

    private String token(Tenant t) {
        return "Bearer " + jwtService.generateAccessToken(t.admin().getId(), t.id(), List.of("ADMIN"), "ADMIN", null);
    }

    private String body(Object categoryId) {
        return """
                {"title":"Bylaws","categoryId":"%s","fileName":"bylaws.pdf","mimeType":"application/pdf","sizeBytes":100}"""
                .formatted(categoryId);
    }

    @Test
    void anExistingSocietyGetsCategoriesOnceFromTheMigration_andCanThenSaveADocument() throws Exception {
        Tenant t = fixtures.tenant();
        Tenant other = fixtures.tenant();
        String v47 = new ClassPathResource("db/migration/V47__document_categories.sql").getContentAsString(StandardCharsets.UTF_8);
        for (int i = 0; i < 2; i++) {
            asSystem(() -> {
                jdbc.execute(v47);
                return null;
            });
        }
        String categories = mockMvc.perform(get(DOCUMENTS + "/categories").header("Authorization", token(t)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(4))
                .andReturn().getResponse().getContentAsString();
        String category = JsonPath.read(categories, "$[0].id");

        mockMvc.perform(post(DOCUMENTS).header("Authorization", token(t)).contentType(MediaType.APPLICATION_JSON).content(body(category)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.categoryId").value(category));
        mockMvc.perform(post(DOCUMENTS).header("Authorization", token(other)).contentType(MediaType.APPLICATION_JSON).content(body(category)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(DOCUMENTS).header("Authorization", token(t)).contentType(MediaType.APPLICATION_JSON).content(body(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        assertEquals(1, asSystem(() -> jdbc.queryForObject("SELECT count(*)::int FROM society_documents WHERE society_id IN (?, ?)",
                Integer.class, t.id(), other.id())));
    }
}
