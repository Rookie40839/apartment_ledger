package com.apartmentledger.auth.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.*;
import com.apartmentledger.auth.repository.*;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.common.exception.*;
import com.apartmentledger.config.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.apartmentledger.common.Emails;
import com.apartmentledger.operations.email.EmailCategory;
import com.apartmentledger.operations.email.EmailMessage;
import com.apartmentledger.operations.email.EmailSender;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final AdminRepository adminRepository;
    private final ResidentRepository residentRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final JwtService jwtService;
    private final PasswordEncoder passwordEncoder;
    private final OtpService otpService;
    private final org.springframework.data.redis.core.StringRedisTemplate redisTemplate;
    private final EmailSender emailSender;
    private final org.springframework.core.env.Environment environment;
    private final SocietyRepository societyRepository;
    private final FlatRepository flatRepository;

    private static final java.util.Set<String> OTP_PURPOSES =
            java.util.Set.of("LOGIN", "REGISTRATION", "CHANGE_PASSWORD", "RESET_PASSWORD");
    /** Purposes where an OTP is only issued to an existing, active account. */
    private static final java.util.Set<String> ACCOUNT_REQUIRED_PURPOSES =
            java.util.Set.of("LOGIN", "RESET_PASSWORD", "CHANGE_PASSWORD");

    /**
     * Login via email + password.
     * Checks admins first, then residents.
     */
    @Transactional
    @SystemScope
    public TokenResponse login(LoginRequest request) {
        return authenticate(request.email(),
                hash -> passwordEncoder.matches(request.password(), hash));
    }

    /**
     * Passwordless login: a valid single-use LOGIN OTP proves ownership of the email.
     */
    @Transactional
    @SystemScope
    public TokenResponse loginWithOtp(OtpLoginRequest request) {
        if (!otpService.verifyOtp(request.identifier(), "LOGIN", request.otp())) {
            throw new UnauthorizedException("Invalid or expired OTP");
        }
        return authenticate(request.identifier(), hash -> true);
    }

    private TokenResponse authenticate(String email, java.util.function.Predicate<String> credentialOk) {
        // Try admin login first
        var adminOpt = adminAccount(email);
        if (adminOpt.isPresent()) {
            Admin admin = adminOpt.get();
            if (!credentialOk.test(admin.getPasswordHash())) {
                throw new UnauthorizedException("Invalid credentials");
            }
            // Checked after the password, so a wrong password never reveals that the account exists.
            com.apartmentledger.common.exception.AccountStatusException.requireActive(admin.getStatus());
            return generateTokenPair(admin.getId(), admin.getSocietyId(),
                    adminRoles(admin), "ADMIN", null);
        }

        // Fall back to resident login
        var residentOpt = residentRepository.findByEmail(email);
        if (residentOpt.isPresent()) {
            Resident resident = residentOpt.get();
            if (!credentialOk.test(resident.getPasswordHash())) {
                throw new UnauthorizedException("Invalid credentials");
            }
            // Checked after the password, so a wrong password never reveals that the account exists.
            com.apartmentledger.common.exception.AccountStatusException.requireActive(resident.getStatus());
            return generateTokenPair(resident.getId(), resident.getSocietyId(),
                    List.of("RESIDENT"), "RESIDENT", resident.getFlatId());
        }

        throw new UnauthorizedException("Invalid credentials");
    }

    /**
     * Send an OTP by email. Mobile numbers are not supported yet.
     * For purposes that need an existing account the response is identical whether or not the
     * account exists, so this endpoint cannot be used to discover registered emails.
     */
    @SystemScope
    public void sendOtp(OtpSendRequest request) {
        String purpose = request.purpose();
        if (!OTP_PURPOSES.contains(purpose)) {
            throw new BadRequestException("Unsupported OTP purpose");
        }
        String identifier = request.identifier();
        if (identifier == null || !identifier.contains("@")) {
            throw new BadRequestException("OTP is only supported for email addresses");
        }
        if (ACCOUNT_REQUIRED_PURPOSES.contains(purpose) && !activeAccountExists(identifier)) {
            log.info("OTP requested for unknown or inactive account (purpose: {})", purpose);
            return;
        }
        String otp = otpService.generateOtp(identifier, purpose);
        if (environment.acceptsProfiles(org.springframework.core.env.Profiles.of("dev"))) {
            log.info("DEV OTP for {} ({}): {}", Emails.mask(identifier), purpose, otp);
        }
        try {
            emailSender.send(EmailMessage.of(EmailCategory.CRITICAL, "otp", identifier, OtpEmailTemplate.subject(purpose),
                    OtpEmailTemplate.html(otp, otpService.expiryMinutes()))
                    .withText(OtpEmailTemplate.text(otp, otpService.expiryMinutes())));
        } catch (RuntimeException e) {
            // Do not reveal failure to the caller: for account-bound purposes that would leak existence.
            log.error("Failed to send OTP email (purpose: {})", purpose, e);
        }
    }

    /**
     * Forgot password: a valid RESET_PASSWORD OTP lets the owner of the email set a new password.
     * All refresh tokens are revoked so other devices are signed out.
     */
    @Transactional
    @SystemScope
    public void resetPassword(ResetPasswordRequest request) {
        if (!otpService.verifyOtp(request.email(), "RESET_PASSWORD", request.otp())) {
            throw new UnauthorizedException("Invalid or expired OTP");
        }
        String newHash = passwordEncoder.encode(request.newPassword());

        var adminOpt = adminAccount(request.email());
        if (adminOpt.isPresent()) {
            Admin admin = adminOpt.get();
            com.apartmentledger.common.exception.AccountStatusException.requireActive(admin.getStatus());
            admin.setPasswordHash(newHash);
            adminRepository.save(admin);
            refreshTokenRepository.revokeAllByUserId(admin.getId());
            return;
        }
        var residentOpt = residentRepository.findByEmail(request.email());
        if (residentOpt.isPresent()) {
            Resident resident = residentOpt.get();
            com.apartmentledger.common.exception.AccountStatusException.requireActive(resident.getStatus());
            resident.setPasswordHash(newHash);
            residentRepository.save(resident);
            refreshTokenRepository.revokeAllByUserId(resident.getId());
            return;
        }
        throw new UnauthorizedException("Invalid or expired OTP");
    }

    /** The email's admin row, unless it is only a rejected one and the email now belongs to a resident (W6). */
    private java.util.Optional<Admin> adminAccount(String email) {
        return adminRepository.findByEmail(email)
                .filter(a -> !"REJECTED".equals(a.getStatus()) || !residentRepository.existsByEmail(email));
    }

    private boolean activeAccountExists(String email) {
        return adminRepository.findByEmail(email).filter(a -> "ACTIVE".equals(a.getStatus())).isPresent()
                || residentRepository.findByEmail(email).filter(r -> "ACTIVE".equals(r.getStatus())).isPresent();
    }

    /**
     * Verify OTP and return a verification token for form completion.
     */
    @SystemScope
    public OtpVerifyResponse verifyOtp(OtpVerifyRequest request) {
        boolean valid = otpService.verifyOtp(request.identifier(), request.purpose(), request.otp());
        if (!valid) {
            throw new UnauthorizedException("Invalid or expired OTP");
        }
        // Generate a short-lived verification token
        String verificationToken = UUID.randomUUID().toString();
        // Store verification token for 15 minutes
        // Registration presents this token to prove the email (EmailVerificationService).
        redisTemplate.opsForValue().set(EmailVerificationService.key(request.identifier()), verificationToken,
                java.time.Duration.ofMinutes(15));
        
        return new OtpVerifyResponse(true, verificationToken);
    }

    /**
     * Refresh access token using a valid refresh token.
     */
    @Transactional
    @SystemScope
    public TokenResponse refreshToken(RefreshTokenRequest request) {
        String tokenHash = HashUtils.sha256(request.refreshToken());
        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new UnauthorizedException("Invalid refresh token"));

        if (stored.getRevoked() || stored.getExpiresAt().isBefore(Instant.now())) {
            throw new UnauthorizedException("Refresh token expired or revoked");
        }

        // Rotate: revoke old token
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);

        // Determine user details — we need to look up from either admin or resident
        // For simplicity, we re-generate using info from the old token's user
        String userType = stored.getUserType();
        UUID userId = stored.getUserId();
        UUID societyId;
        List<String> roles;
        UUID flatId;

        if ("ADMIN".equals(userType)) {
            Admin admin = adminRepository.findById(userId)
                    .orElseThrow(() -> new UnauthorizedException("User not found"));
            com.apartmentledger.common.exception.AccountStatusException.requireActive(admin.getStatus());
            societyId = admin.getSocietyId();
            roles = adminRoles(admin);
            flatId = null;
        } else {
            Resident resident = residentRepository.findById(userId)
                    .orElseThrow(() -> new UnauthorizedException("User not found"));
            com.apartmentledger.common.exception.AccountStatusException.requireActive(resident.getStatus());
            societyId = resident.getSocietyId();
            roles = List.of("RESIDENT");
            flatId = resident.getFlatId();
        }

        return generateTokenPair(userId, societyId, roles, userType, flatId);
    }

    /**
     * Logout: revoke refresh token.
     */
    @Transactional
    @SystemScope
    public void logout(String refreshToken) {
        String tokenHash = HashUtils.sha256(refreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    /**
     * Changes the caller's password and signs out every other device: all refresh tokens are revoked,
     * then a fresh pair is issued for this device, so the caller stays signed in.
     */
    @Auditable(module = "ACCOUNT", action = "CHANGE_PASSWORD")
    @Transactional
    public TokenResponse changePassword(UUID userId, String userType, ChangePasswordRequest request) {
        TokenResponse fresh;
        if ("ADMIN".equals(userType)) {
            Admin admin = adminRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Admin not found"));
            if (!passwordEncoder.matches(request.currentPassword(), admin.getPasswordHash())) {
                throw new BadRequestException("Current password is incorrect");
            }
            admin.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            adminRepository.save(admin);
            refreshTokenRepository.revokeAllByUserId(userId);
            fresh = generateTokenPair(admin.getId(), admin.getSocietyId(), adminRoles(admin), "ADMIN", null);
        } else {
            Resident resident = residentRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Resident not found"));
            if (!passwordEncoder.matches(request.currentPassword(), resident.getPasswordHash())) {
                throw new BadRequestException("Current password is incorrect");
            }
            resident.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            residentRepository.save(resident);
            refreshTokenRepository.revokeAllByUserId(userId);
            fresh = generateTokenPair(resident.getId(), resident.getSocietyId(), List.of("RESIDENT"), "RESIDENT",
                    resident.getFlatId());
        }
        return fresh;
    }

    // --- Internal helpers ---

    /** FT6: the caller's own details, looked up within the caller's society. */
    @Transactional(readOnly = true)
    public com.apartmentledger.auth.dto.MeResponse me(UUID userId, String userType, UUID societyId) {
        String societyName = societyRepository.findById(societyId).map(Society::getName).orElse(null);
        if ("ADMIN".equals(userType)) {
            Admin admin = adminRepository.findByIdAndSocietyId(userId, societyId)
                    .orElseThrow(() -> new com.apartmentledger.common.exception.ResourceNotFoundException("Account not found"));
            return new com.apartmentledger.auth.dto.MeResponse(admin.getId(), "ADMIN", admin.getRole(), admin.getFullName(),
                    admin.getEmail(), admin.getMobile(), null, null, societyId, societyName);
        }
        Resident resident = residentRepository.findById(userId)
                .filter(r -> societyId.equals(r.getSocietyId()))
                .orElseThrow(() -> new com.apartmentledger.common.exception.ResourceNotFoundException("Account not found"));
        String flatLabel = resident.getFlatId() == null ? null : flatRepository.findById(resident.getFlatId())
                .map(f -> (f.getBlock() == null || f.getBlock().isBlank() ? "" : f.getBlock().trim() + "-") + f.getFlatNumber())
                .orElse(null);
        return new com.apartmentledger.auth.dto.MeResponse(resident.getId(), "RESIDENT", "RESIDENT", resident.getFullName(),
                resident.getEmail(), resident.getMobile(), resident.getAptCode(), flatLabel, societyId, societyName);
    }

    /** The admin's society role, plus PLATFORM_ADMIN for platform admins (FT5). */
    static List<String> adminRoles(Admin admin) {
        return admin.isPlatformAdmin() ? List.of(admin.getRole(), "PLATFORM_ADMIN") : List.of(admin.getRole());
    }

    private TokenResponse generateTokenPair(UUID userId, UUID societyId,
                                            List<String> roles, String userType, UUID flatId) {
        String accessToken = jwtService.generateAccessToken(userId, societyId, roles, userType, flatId);
        String refreshToken = jwtService.generateRefreshToken(userId, societyId, roles, userType, flatId);

        // Store refresh token hash
        RefreshToken entity = RefreshToken.builder()
                .userId(userId)
                .userType(userType)
                .tokenHash(HashUtils.sha256(refreshToken))
                .expiresAt(Instant.now().plusMillis(604_800_000L)) // 7 days
                .revoked(false)
                .build();
        refreshTokenRepository.save(entity);

        // Return primary role for backward compat with frontend
        String primaryRole = roles != null && !roles.isEmpty() ? roles.get(0) : null;
        return new TokenResponse(accessToken, refreshToken, primaryRole, userType, societyId);
    }
}
