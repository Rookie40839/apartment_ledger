package com.apartmentledger.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalExceptionHandlerRateLimitTest {

    @Test
    void rateLimitMapsTo429WithRetryAfterHeader() {
        ResponseEntity<GlobalExceptionHandler.ErrorResponse> res =
                new GlobalExceptionHandler().handleRateLimit(new RateLimitExceededException(90));

        assertEquals(HttpStatus.TOO_MANY_REQUESTS, res.getStatusCode());
        assertEquals("90", res.getHeaders().getFirst("Retry-After"));
        assertTrue(res.getBody().message().contains("2 minute"));
    }
}
