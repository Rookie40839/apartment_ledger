package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.service.AuthService;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(value = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final com.apartmentledger.auth.service.AccountDeletionService accountDeletionService;
    private final com.apartmentledger.auth.service.AuthRateLimitService rateLimits;
    private final WebRefreshCookies webCookies;

    @PostMapping("/login")
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest request,
                                               jakarta.servlet.http.HttpServletRequest http) {
        rateLimits.checkLogin(request.email(), http.getRemoteAddr());
        return webCookies.respond(webCookies.isWeb(http), authService.login(request));
    }

    @PostMapping("/otp/send")
    public ResponseEntity<Void> sendOtp(@Valid @RequestBody OtpSendRequest request,
                                        jakarta.servlet.http.HttpServletRequest http) {
        rateLimits.checkOtpSend(request.identifier(), http.getRemoteAddr());
        authService.sendOtp(request);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/otp/verify")
    public ResponseEntity<OtpVerifyResponse> verifyOtp(@Valid @RequestBody OtpVerifyRequest request,
                                                       jakarta.servlet.http.HttpServletRequest http) {
        rateLimits.checkOtpVerify(request.identifier(), http.getRemoteAddr());
        return ResponseEntity.ok(authService.verifyOtp(request));
    }

    @PostMapping("/otp/login")
    public ResponseEntity<TokenResponse> otpLogin(@Valid @RequestBody OtpLoginRequest request,
                                                  jakarta.servlet.http.HttpServletRequest http) {
        rateLimits.checkOtpVerify(request.identifier(), http.getRemoteAddr());
        return webCookies.respond(webCookies.isWeb(http), authService.loginWithOtp(request));
    }

    @PostMapping("/password/reset")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request,
                                              jakarta.servlet.http.HttpServletRequest http) {
        rateLimits.checkOtpVerify(request.email(), http.getRemoteAddr());
        authService.resetPassword(request);
        return ResponseEntity.ok().build();
    }

    /** The body's token (Android), or else the web cookie, which must come from an allowed Origin (WB1). */
    @PostMapping("/refresh")
    public ResponseEntity<TokenResponse> refresh(@RequestBody(required = false) RefreshTokenRequest request,
                                                 jakarta.servlet.http.HttpServletRequest http) {
        String token = request == null ? null : request.refreshToken();
        boolean fromCookie = false;
        if (token == null || token.isBlank()) {
            token = webCookies.fromCookie(http);
            if (token == null) {
                throw new com.apartmentledger.common.exception.BadRequestException("refreshToken is required");
            }
            webCookies.requireAllowedOrigin(http);
            fromCookie = true;
        }
        TokenResponse tokens = authService.refreshToken(new RefreshTokenRequest(token));
        return webCookies.respond(fromCookie || webCookies.isWeb(http), tokens);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@RequestBody(required = false) RefreshTokenRequest request,
                                       jakarta.servlet.http.HttpServletRequest http) {
        String token = request == null ? null : request.refreshToken();
        if (token == null || token.isBlank()) token = webCookies.fromCookie(http);
        if (token != null) authService.logout(token);
        return ResponseEntity.ok().header(org.springframework.http.HttpHeaders.SET_COOKIE, webCookies.clearHeader()).build();
    }

    @PostMapping("/delete-account")
    public ResponseEntity<Void> deleteAccount(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @Valid @RequestBody DeleteAccountRequest request) {
        accountDeletionService.deleteAccount(principal.userId(), principal.userType(), request.password());
        return ResponseEntity.noContent().build();
    }

    /** FT6: the caller's own profile. Identity and society come only from the token. */
    @GetMapping("/me")
    @org.springframework.security.access.prepost.PreAuthorize("isAuthenticated()")
    public ResponseEntity<com.apartmentledger.auth.dto.MeResponse> me(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(authService.me(principal.userId(), principal.userType(), principal.societyId()));
    }

    @PostMapping("/change-password")
    public ResponseEntity<TokenResponse> changePassword(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            jakarta.servlet.http.HttpServletRequest http) {
        // Other devices are signed out; this one gets a fresh token pair so it stays signed in.
        return webCookies.respond(webCookies.isWeb(http),
                authService.changePassword(principal.userId(), principal.userType(), request));
    }
}
