package com.apartmentledger.common.exception;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.SQLException;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Drives each handler through a real MVC dispatch, so the status, body and headers are what a client sees. */
@ExtendWith(OutputCaptureExtension.class)
class GlobalExceptionHandlerTest {

    record Body(String name) {}

    @RestController
    static class ThrowingController {
        @GetMapping("/iae")
        String iae() {
            throw new IllegalArgumentException("internal detail: index 7 out of bounds");
        }

        @GetMapping("/integrity")
        String integrity() {
            throw new DataIntegrityViolationException("could not execute statement",
                    new SQLException("violates check constraint \"le_account_type_check\""));
        }

        @PostMapping("/body")
        String body(@RequestBody Body body) {
            return body.name();
        }

        @GetMapping("/thing/{id}")
        String thing(@PathVariable UUID id) {
            return id.toString();
        }

        @GetMapping("/ise")
        String ise() {
            throw new IllegalStateException("internal detail: entity manager closed");
        }

        @GetMapping("/boom")
        String boom() {
            throw new NullPointerException("secret.internal.Field was null");
        }
    }

    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.standaloneSetup(new ThrowingController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void strayIllegalArgumentIsALogged500NotA400(CapturedOutput output) throws Exception {
        String json = mvc.perform(get("/iae"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.requestId").exists())
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.contains("index 7"));
        assertTrue(output.getOut().contains("Unhandled exception"));
        assertTrue(output.getOut().contains("index 7 out of bounds"), "stack trace and message are logged");
    }

    @Test
    void dataIntegrityViolationIs409AndDoesNotLeakTheConstraintName(CapturedOutput output) throws Exception {
        String json = mvc.perform(get("/integrity"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The request conflicts with existing data"))
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.contains("le_account_type_check"));
        assertFalse(json.contains("constraint"));
        assertTrue(output.getOut().contains("[constraint=le_account_type_check]"), "constraint name is logged");
    }

    @Test
    void constraintNameComesFromHibernateWhenTheMessageHasNone() {
        var cause = new org.hibernate.exception.ConstraintViolationException(
                "could not execute statement", new SQLException("duplicate key"), "fbc_flat_id_unique");
        assertEquals("fbc_flat_id_unique",
                GlobalExceptionHandler.constraintName(new DataIntegrityViolationException("x", cause)));
        assertEquals("unknown", GlobalExceptionHandler.constraintName(new DataIntegrityViolationException("x")));
    }

    @Test
    void illegalStateIsA409WithoutTheInternalMessage(CapturedOutput output) throws Exception {
        String json = mvc.perform(get("/ise"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("The request conflicts with the current state. Refresh and try again."))
                .andReturn().getResponse().getContentAsString();
        assertFalse(json.contains("entity manager"));
        assertTrue(output.getOut().contains("entity manager closed"), "the real message is logged");
    }

    @Test
    void malformedJsonIs400() throws Exception {
        mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON).content("{\"name\": "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request body is missing or malformed"));
    }

    @Test
    void missingBodyIs400() throws Exception {
        mvc.perform(post("/body").contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void badUuidInPathIs400() throws Exception {
        mvc.perform(get("/thing/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for id"));
    }

    @Test
    void unexpectedExceptionIs500WithGenericMessageRequestIdAndLoggedStackTrace(CapturedOutput output) throws Exception {
        var res = mvc.perform(get("/boom"))
                .andExpect(status().isInternalServerError())
                .andExpect(header().exists(GlobalExceptionHandler.REQUEST_ID_HEADER))
                .andExpect(jsonPath("$.requestId").exists())
                .andReturn().getResponse();

        String requestId = res.getHeader(GlobalExceptionHandler.REQUEST_ID_HEADER);
        assertNotNull(requestId);
        String json = res.getContentAsString();
        assertTrue(json.contains(requestId));
        assertFalse(json.contains("secret.internal.Field"));
        assertFalse(json.contains("NullPointerException"));

        // The log has the id and the full stack trace, so support can find it from what the user reports.
        assertTrue(output.getOut().contains("requestId=" + requestId) || output.getErr().contains("requestId=" + requestId));
        String all = output.getAll();
        assertTrue(all.contains("java.lang.NullPointerException: secret.internal.Field was null"));
        assertTrue(all.contains("at com.apartmentledger.common.exception.GlobalExceptionHandlerTest$ThrowingController.boom"));
    }

    @Test
    void handledErrorsDoNotCarryARequestId() throws Exception {
        String json = mvc.perform(get("/integrity")).andReturn().getResponse().getContentAsString();
        assertFalse(json.contains("requestId"));
        assertEquals(-1, json.indexOf("\"errors\":null"));
    }
}
