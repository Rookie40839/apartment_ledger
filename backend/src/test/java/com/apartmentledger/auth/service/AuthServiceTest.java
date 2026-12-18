package com.apartmentledger.auth.service;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.RefreshToken;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.UnauthorizedException;
import com.apartmentledger.config.security.JwtService;
import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.support.Mail;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private AdminRepository adminRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private JwtService jwtService;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private OtpService otpService;
    @Mock private StringRedisTemplate redisTemplate;
    @Mock private EmailSender emailSender;
    @Mock private Environment environment;
    @Mock private SocietyRepository societyRepository;
    @Mock private FlatRepository flatRepository;
    @InjectMocks private AuthService service;

    private Admin admin(String status) {
        Admin a = new Admin();
        a.setId(UUID.randomUUID());
        a.setSocietyId(UUID.randomUUID());
        a.setRole("ADMIN");
        a.setStatus(status);
        a.setPasswordHash("old-hash");
        return a;
    }

    @Test
    void sendOtpRejectsNonEmailIdentifier() {
        assertThrows(BadRequestException.class,
                () -> service.sendOtp(new OtpSendRequest("9876543210", "LOGIN")));
        verifyNoInteractions(otpService, emailSender);
    }

    @Test
    void sendOtpRejectsUnknownPurpose() {
        assertThrows(BadRequestException.class,
                () -> service.sendOtp(new OtpSendRequest("a@x.com", "HACK")));
    }

    @Test
    void loginOtpForUnknownAccountSendsNothingAndDoesNotThrow() {
        when(adminRepository.findByEmail("nobody@x.com")).thenReturn(Optional.empty());
        when(residentRepository.findByEmail("nobody@x.com")).thenReturn(Optional.empty());

        assertDoesNotThrow(() -> service.sendOtp(new OtpSendRequest("nobody@x.com", "LOGIN")));

        verify(otpService, never()).generateOtp(anyString(), anyString());
        verifyNoInteractions(emailSender);
    }

    @Test
    void loginOtpForActiveAdminEmailsTheCode() {
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(admin("ACTIVE")));
        when(otpService.generateOtp("a@x.com", "LOGIN")).thenReturn("123456");

        service.sendOtp(new OtpSendRequest("a@x.com", "LOGIN"));

        ArgumentCaptor<com.apartmentledger.operations.email.EmailMessage> mail =
                ArgumentCaptor.forClass(com.apartmentledger.operations.email.EmailMessage.class);
        verify(emailSender).send(mail.capture());
        assertEquals("a@x.com", mail.getValue().to());
        assertEquals(com.apartmentledger.operations.email.EmailCategory.CRITICAL, mail.getValue().category());
        assertTrue(mail.getValue().html().contains("123456"));
        assertTrue(mail.getValue().text().contains("123456"), "a plain-text version too");
    }

    @Test
    void emailFailureDoesNotSurfaceToTheCaller() {
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(admin("ACTIVE")));
        when(otpService.generateOtp("a@x.com", "LOGIN")).thenReturn("123456");
        doThrow(new RuntimeException("ses down")).when(emailSender).send(Mail.mail(null, null, null));

        assertDoesNotThrow(() -> service.sendOtp(new OtpSendRequest("a@x.com", "LOGIN")));
    }

    @Test
    void otpLoginWithBadOtpIsUnauthorized() {
        when(otpService.verifyOtp("a@x.com", "LOGIN", "000000")).thenReturn(false);

        assertThrows(UnauthorizedException.class,
                () -> service.loginWithOtp(new OtpLoginRequest("a@x.com", "000000")));
        verifyNoInteractions(jwtService);
    }

    @Test
    void otpLoginWithValidOtpIssuesTokens() {
        Admin a = admin("ACTIVE");
        when(otpService.verifyOtp("a@x.com", "LOGIN", "123456")).thenReturn(true);
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(a));
        when(jwtService.generateAccessToken(any(), any(), any(), any(), any())).thenReturn("access");
        when(jwtService.generateRefreshToken(any(), any(), any(), any(), any())).thenReturn("refresh");

        TokenResponse res = service.loginWithOtp(new OtpLoginRequest("a@x.com", "123456"));

        assertEquals("access", res.accessToken());
        assertEquals("refresh", res.refreshToken());
        assertEquals("ADMIN", res.role());
        assertEquals(a.getSocietyId(), res.societyId());
    }

    @Test
    void resetPasswordWithValidOtpSetsNewHashAndRevokesSessions() {
        Admin a = admin("ACTIVE");
        when(otpService.verifyOtp("a@x.com", "RESET_PASSWORD", "123456")).thenReturn(true);
        when(passwordEncoder.encode("newpassword1")).thenReturn("new-hash");
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(a));

        service.resetPassword(new ResetPasswordRequest("a@x.com", "123456", "newpassword1"));

        assertEquals("new-hash", a.getPasswordHash());
        verify(adminRepository).save(a);
        verify(refreshTokenRepository).revokeAllByUserId(a.getId());
    }

    @Test
    void resetPasswordWithBadOtpChangesNothing() {
        when(otpService.verifyOtp("a@x.com", "RESET_PASSWORD", "000000")).thenReturn(false);

        assertThrows(UnauthorizedException.class,
                () -> service.resetPassword(new ResetPasswordRequest("a@x.com", "000000", "newpassword1")));
        verifyNoInteractions(adminRepository, passwordEncoder);
    }

    @Test
    void refreshIsRejectedForADeactivatedAccount() {
        Admin a = admin("INACTIVE");
        RefreshToken stored = RefreshToken.builder()
                .userId(a.getId()).userType("ADMIN")
                .tokenHash(HashUtils.sha256("tok"))
                .expiresAt(Instant.now().plusSeconds(600))
                .revoked(false).build();
        when(refreshTokenRepository.findByTokenHash(HashUtils.sha256("tok"))).thenReturn(Optional.of(stored));
        when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));

        // The token itself is fine; the account is not allowed in. 403, and both clients sign out on it.
        assertThrows(ForbiddenException.class,
                () -> service.refreshToken(new RefreshTokenRequest("tok")));
    }

    @Test
    void loginToAnInactiveAccountWithTheRightPasswordIsForbidden() {
        Admin a = admin("INACTIVE");
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("right", "old-hash")).thenReturn(true);

        assertThrows(ForbiddenException.class, () -> service.login(new LoginRequest("a@x.com", "right")));
    }

    @Test
    void wrongPasswordOnAnInactiveAccountLooksLikeAnyWrongPassword() {
        Admin a = admin("INACTIVE");
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("wrong", "old-hash")).thenReturn(false);

        UnauthorizedException ex = assertThrows(UnauthorizedException.class,
                () -> service.login(new LoginRequest("a@x.com", "wrong")));
        assertEquals("Invalid credentials", ex.getMessage());
    }

    @Test
    void resetPasswordForAnInactiveAccountIsForbiddenAndChangesNothing() {
        Admin a = admin("INACTIVE");
        when(otpService.verifyOtp("a@x.com", "RESET_PASSWORD", "123456")).thenReturn(true);
        when(adminRepository.findByEmail("a@x.com")).thenReturn(Optional.of(a));

        assertThrows(ForbiddenException.class,
                () -> service.resetPassword(new ResetPasswordRequest("a@x.com", "123456", "newpassword1")));
        assertEquals("old-hash", a.getPasswordHash());
        verify(refreshTokenRepository, never()).revokeAllByUserId(any());
    }

    @Test
    void changePasswordSignsOutOtherDevicesButKeepsThisOne() {
        Admin a = admin("ACTIVE");
        when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("current-pw", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("brand-new-pw")).thenReturn("new-hash");
        when(jwtService.generateAccessToken(any(), any(), any(), any(), any())).thenReturn("access2");
        when(jwtService.generateRefreshToken(any(), any(), any(), any(), any())).thenReturn("refresh2");

        TokenResponse res = service.changePassword(a.getId(), "ADMIN", new ChangePasswordRequest("current-pw", "brand-new-pw"));

        assertEquals("new-hash", a.getPasswordHash());
        // Revoke everything first, then store the new refresh token for this device.
        var order = inOrder(refreshTokenRepository);
        order.verify(refreshTokenRepository).revokeAllByUserId(a.getId());
        order.verify(refreshTokenRepository).save(any(RefreshToken.class));
        assertEquals("access2", res.accessToken());
        assertEquals("refresh2", res.refreshToken());
    }

    @Test
    void changePasswordWithWrongCurrentPasswordChangesNothing() {
        Admin a = admin("ACTIVE");
        when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("nope", "old-hash")).thenReturn(false);

        assertThrows(BadRequestException.class,
                () -> service.changePassword(a.getId(), "ADMIN", new ChangePasswordRequest("nope", "brand-new-pw")));
        assertEquals("old-hash", a.getPasswordHash());
        verify(refreshTokenRepository, never()).revokeAllByUserId(any());
    }
}
