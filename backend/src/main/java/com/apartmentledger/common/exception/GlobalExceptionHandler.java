package com.apartmentledger.common.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    public static final String REQUEST_ID_HEADER = "X-Request-Id";

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResourceFound(org.springframework.web.servlet.resource.NoResourceFoundException ex) {
        return buildResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex) {
        return ResponseEntity.badRequest().body(new ErrorResponse(
                HttpStatus.BAD_REQUEST.value(), ex.getMessage(), Instant.now(), null, null, ex.getCode()));
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ErrorResponse> handleConflict(ConflictException ex) {
        return buildResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * A state the request cannot be applied to (often a race). 409 so the client refreshes; the
     * message can be internal (Spring and Hibernate throw this too), so it is logged, not returned.
     */
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ErrorResponse> handleIllegalState(IllegalStateException ex) {
        log.warn("Conflict: {}", ex.getMessage(), ex);
        return buildResponse(HttpStatus.CONFLICT, "The request conflicts with the current state. Refresh and try again.");
    }

    /** Two people changed one row at the same moment (Bill.version, or it was deleted); the second change was not saved. */
    @ExceptionHandler({org.springframework.dao.OptimisticLockingFailureException.class,
            jakarta.persistence.OptimisticLockException.class})
    public ResponseEntity<ErrorResponse> handleStaleWrite(Exception ex) {
        log.warn("Stale write refused: {}", ex.getMessage());
        boolean bill = ex instanceof org.springframework.orm.ObjectOptimisticLockingFailureException o
                && com.apartmentledger.accounting.entity.Bill.class.getName().equals(o.getPersistentClassName());
        return buildResponse(HttpStatus.CONFLICT, (bill ? "This bill" : "This")
                + " changed while you were working; reload and try again");
    }

    @ExceptionHandler(UnauthorizedException.class)
    public ResponseEntity<ErrorResponse> handleUnauthorized(UnauthorizedException ex) {
        return buildResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(AccountStatusException.class)
    public ResponseEntity<ErrorResponse> handleAccountStatus(AccountStatusException ex) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(new ErrorResponse(HttpStatus.FORBIDDEN.value(), ex.getMessage(), Instant.now(), null, null, ex.getCode()));
    }

    @ExceptionHandler(ForbiddenException.class)
    public ResponseEntity<ErrorResponse> handleForbidden(ForbiddenException ex) {
        return buildResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(org.springframework.security.access.AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(org.springframework.security.access.AccessDeniedException ex) {
        return buildResponse(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        ex.getBindingResult().getAllErrors().forEach(error -> {
            String field = ((FieldError) error).getField();
            String message = error.getDefaultMessage();
            errors.put(field, message);
        });
        ErrorResponse response = new ErrorResponse(
                HttpStatus.BAD_REQUEST.value(),
                "Validation failed",
                Instant.now(),
                errors
        );
        return ResponseEntity.badRequest().body(response);
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ErrorResponse> handleRateLimit(RateLimitExceededException ex) {
        ErrorResponse response = new ErrorResponse(
                HttpStatus.TOO_MANY_REQUESTS.value(), ex.getMessage(), Instant.now(), null);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header("Retry-After", String.valueOf(ex.getRetryAfterSeconds()))
                .body(response);
    }

    // No IllegalArgumentException handler on purpose: a client error is a BadRequestException we
    // throw ourselves. A stray IllegalArgumentException is a bug and goes to the catch-all (logged 500).

    /** A constraint the database enforces. The constraint name and SQL stay in the log, never in the response. */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(DataIntegrityViolationException ex) {
        log.warn("Data integrity violation [constraint={}]: {}",
                constraintName(ex), ex.getMostSpecificCause().getMessage());
        return buildResponse(HttpStatus.CONFLICT, "The request conflicts with existing data");
    }

    private static final java.util.regex.Pattern CONSTRAINT_IN_MESSAGE =
            java.util.regex.Pattern.compile("constraint \"([^\"]+)\"");

    /** The violated constraint's name: Hibernate carries it for JPA writes; PostgreSQL's message has it for plain JDBC. */
    static String constraintName(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof org.hibernate.exception.ConstraintViolationException cve && cve.getConstraintName() != null) {
                return cve.getConstraintName();
            }
            if (t.getMessage() != null) {
                java.util.regex.Matcher m = CONSTRAINT_IN_MESSAGE.matcher(t.getMessage());
                if (m.find()) {
                    return m.group(1);
                }
            }
        }
        return "unknown";
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpMessageNotReadableException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Request body is missing or malformed");
    }

    /** e.g. a path variable that is not a valid UUID. */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Invalid value for " + ex.getName());
    }

    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParam(MissingServletRequestParameterException ex) {
        return buildResponse(HttpStatus.BAD_REQUEST, "Missing parameter " + ex.getParameterName());
    }

    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(org.springframework.web.HttpRequestMethodNotSupportedException ex) {
        return withHeaders(HttpStatus.METHOD_NOT_ALLOWED, ex.getMethod() + " is not supported here", ex.getHeaders());
    }

    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMediaType(org.springframework.web.HttpMediaTypeNotSupportedException ex) {
        return withHeaders(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Send the request as application/json", ex.getHeaders());
    }

    /** With the Allow or Accept header that says what would work. */
    private ResponseEntity<ErrorResponse> withHeaders(HttpStatus status, String message, org.springframework.http.HttpHeaders headers) {
        return ResponseEntity.status(status).headers(headers)
                .body(new ErrorResponse(status.value(), message, Instant.now(), null));
    }

    /** Anything unexpected: full stack trace in the log under a request id; the client gets only the id. */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneral(Exception ex) {
        String requestId = UUID.randomUUID().toString();
        log.error("Unhandled exception [requestId={}]", requestId, ex);
        ErrorResponse response = new ErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR.value(),
                "An unexpected error occurred. Quote request id " + requestId + " when reporting this.",
                Instant.now(), null, requestId);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .header(REQUEST_ID_HEADER, requestId)
                .body(response);
    }

    private ResponseEntity<ErrorResponse> buildResponse(HttpStatus status, String message) {
        ErrorResponse response = new ErrorResponse(status.value(), message, Instant.now(), null);
        return ResponseEntity.status(status).body(response);
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ErrorResponse(int status, String message, Instant timestamp, Map<String, String> errors, String requestId,
                                String code) {
        public ErrorResponse(int status, String message, Instant timestamp, Map<String, String> errors) {
            this(status, message, timestamp, errors, null, null);
        }

        public ErrorResponse(int status, String message, Instant timestamp, Map<String, String> errors, String requestId) {
            this(status, message, timestamp, errors, requestId, null);
        }
    }
}
