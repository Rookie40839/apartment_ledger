package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.TokenResponse;
import com.apartmentledger.common.exception.ForbiddenException;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

/**
 * WB1: the web app keeps its refresh token in an HttpOnly cookie instead of JavaScript storage.
 *
 * <p>Only requests that say {@code X-Client: web} get the cookie, and for them the refresh token is
 * left out of the JSON body, so page scripts never see it. Android sends no such header and keeps
 * the body flow unchanged. A refresh that uses the cookie must come from an Origin listed in
 * CORS_ORIGINS; SameSite=Strict already keeps other sites from sending it.
 */
@Component
public class WebRefreshCookies {

    static final String COOKIE = "al_refresh";
    static final String PATH = "/api/v1/auth";
    static final String CLIENT_HEADER = "X-Client";

    private final Set<String> allowedOrigins;
    private final Duration maxAge;

    public WebRefreshCookies(@Value("${app.cors.allowed-origins}") String allowedOrigins,
                             @Value("${app.jwt.refresh-expiry-ms}") long refreshExpiryMs) {
        this.allowedOrigins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(o -> !o.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
        this.maxAge = Duration.ofMillis(refreshExpiryMs);
    }

    public boolean isWeb(HttpServletRequest request) {
        return "web".equalsIgnoreCase(request.getHeader(CLIENT_HEADER));
    }

    /** The refresh token from the cookie, or null. */
    public String fromCookie(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (COOKIE.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) {
                return c.getValue();
            }
        }
        return null;
    }

    /** A cookie-based refresh must come from one of our own origins. */
    public void requireAllowedOrigin(HttpServletRequest request) {
        String origin = request.getHeader(HttpHeaders.ORIGIN);
        if (origin == null || !allowedOrigins.contains(origin)) {
            throw new ForbiddenException("Origin not allowed");
        }
    }

    /** For a web client: the token pair with the refresh token moved into the cookie. Otherwise unchanged. */
    public ResponseEntity<TokenResponse> respond(boolean web, TokenResponse tokens) {
        if (!web) return ResponseEntity.ok(tokens);
        TokenResponse body = new TokenResponse(tokens.accessToken(), null, tokens.role(), tokens.userType(), tokens.societyId());
        return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, cookie(tokens.refreshToken(), maxAge).toString()).body(body);
    }

    public String clearHeader() {
        return cookie("", Duration.ZERO).toString();
    }

    private ResponseCookie cookie(String value, Duration age) {
        return ResponseCookie.from(COOKIE, value)
                .httpOnly(true)
                .secure(true)
                .sameSite("Strict")
                .path(PATH)
                .maxAge(age)
                .build();
    }
}
