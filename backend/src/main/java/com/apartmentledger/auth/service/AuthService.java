package com.apartmentledger.auth.service;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.*;
import com.apartmentledger.auth.repository.*;
import com.apartmentledger.common.exception.*;
import com.apartmentledger.config.security.JwtService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.HexFormat;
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

    /**
     * Login via email + password.
     * Checks admins first, then residents.
     */
    @Transactional
    public TokenResponse login(LoginRequest request) {
        // Try admin login first
        var adminOpt = adminRepository.findByEmail(request.email());
        if (adminOpt.isPresent()) {
            Admin admin = adminOpt.get();
            if (!"ACTIVE".equals(admin.getStatus())) {
                throw new UnauthorizedException("Account is inactive");
            }
            if (!passwordEncoder.matches(request.password(), admin.getPasswordHash())) {
                throw new UnauthorizedException("Invalid credentials");
            }
            return generateTokenPair(admin.getId(), admin.getSocietyId(), admin.getRole(), "ADMIN");
        }

        // Fall back to resident login
        var residentOpt = residentRepository.findByEmail(request.email());
        if (residentOpt.isPresent()) {
            Resident resident = residentOpt.get();
            if (!"ACTIVE".equals(resident.getStatus())) {
                throw new UnauthorizedException("Account is inactive");
            }
            if (!passwordEncoder.matches(request.password(), resident.getPasswordHash())) {
                throw new UnauthorizedException("Invalid credentials");
            }
            return generateTokenPair(resident.getId(), resident.getSocietyId(), "RESIDENT", "RESIDENT");
        }

        throw new UnauthorizedException("Invalid credentials");
    }

    /**
     * Send OTP to email or mobile.
     */
    public void sendOtp(OtpSendRequest request) {
        String otp = otpService.generateOtp(request.identifier(), request.purpose());
        // TODO: Send OTP via email/SMS in Phase 2 (SES integration)
        log.info("OTP for {}: {} (dev mode - logged, not sent)", request.identifier(), otp);
    }

    /**
     * Verify OTP and return a verification token for form completion.
     */
    public OtpVerifyResponse verifyOtp(OtpVerifyRequest request) {
        boolean valid = otpService.verifyOtp(request.identifier(), request.purpose(), request.otp());
        if (!valid) {
            throw new UnauthorizedException("Invalid or expired OTP");
        }
        // Generate a short-lived verification token
        String verificationToken = UUID.randomUUID().toString();
        // Store verification token for 15 minutes
        redisTemplate.opsForValue().set("verified:" + request.identifier(), verificationToken, java.time.Duration.ofMinutes(15));
        
        return new OtpVerifyResponse(true, verificationToken);
    }

    /**
     * Refresh access token using a valid refresh token.
     */
    @Transactional
    public TokenResponse refreshToken(RefreshTokenRequest request) {
        String tokenHash = sha256(request.refreshToken());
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
        String role;

        if ("ADMIN".equals(userType)) {
            Admin admin = adminRepository.findById(userId)
                    .orElseThrow(() -> new UnauthorizedException("User not found"));
            societyId = admin.getSocietyId();
            role = admin.getRole();
        } else {
            Resident resident = residentRepository.findById(userId)
                    .orElseThrow(() -> new UnauthorizedException("User not found"));
            societyId = resident.getSocietyId();
            role = "RESIDENT";
        }

        return generateTokenPair(userId, societyId, role, userType);
    }

    /**
     * Logout: revoke refresh token.
     */
    @Transactional
    public void logout(String refreshToken) {
        String tokenHash = sha256(refreshToken);
        refreshTokenRepository.findByTokenHash(tokenHash).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    /**
     * Change password: verify old, hash new, revoke all refresh tokens.
     */
    @Transactional
    public void changePassword(UUID userId, String userType, ChangePasswordRequest request) {
        if ("ADMIN".equals(userType)) {
            Admin admin = adminRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Admin not found"));
            if (!passwordEncoder.matches(request.currentPassword(), admin.getPasswordHash())) {
                throw new BadRequestException("Current password is incorrect");
            }
            admin.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            adminRepository.save(admin);
        } else {
            Resident resident = residentRepository.findById(userId)
                    .orElseThrow(() -> new ResourceNotFoundException("Resident not found"));
            if (!passwordEncoder.matches(request.currentPassword(), resident.getPasswordHash())) {
                throw new BadRequestException("Current password is incorrect");
            }
            resident.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            residentRepository.save(resident);
        }

        // Revoke all refresh tokens for this user
        refreshTokenRepository.revokeAllByUserId(userId);
    }

    // --- Internal helpers ---

    private TokenResponse generateTokenPair(UUID userId, UUID societyId, String role, String userType) {
        String accessToken = jwtService.generateAccessToken(userId, societyId, role, userType);
        String refreshToken = jwtService.generateRefreshToken(userId, societyId, role, userType);

        // Store refresh token hash
        RefreshToken entity = RefreshToken.builder()
                .userId(userId)
                .userType(userType)
                .tokenHash(sha256(refreshToken))
                .expiresAt(Instant.now().plusMillis(604_800_000L)) // 7 days
                .revoked(false)
                .build();
        refreshTokenRepository.save(entity);

        return new TokenResponse(accessToken, refreshToken, role, userType, societyId);
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
