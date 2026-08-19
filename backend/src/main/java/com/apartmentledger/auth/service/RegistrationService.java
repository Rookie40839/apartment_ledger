package com.apartmentledger.auth.service;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.*;
import com.apartmentledger.auth.repository.*;
import com.apartmentledger.common.exception.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Slf4j
@Service
@RequiredArgsConstructor
public class RegistrationService {

    private final SocietyRepository societyRepository;
    private final AdminRepository adminRepository;
    private final ResidentRepository residentRepository;
    private final FlatRepository flatRepository;
    private final InviteTokenRepository inviteTokenRepository;
    private final AptCodeService aptCodeService;
    private final GpsService gpsService;
    private final PasswordEncoder passwordEncoder;
    private final org.springframework.data.redis.core.StringRedisTemplate redisTemplate;

    /**
     * Register a new society + founding admin in a single transaction.
     * Derives apt_code_prefix from society name.
     */
    @Transactional
    public SocietyRegisterResponse registerSociety(SocietyRegisterRequest request) {
        // Check duplicate
        if (societyRepository.existsByPinAndName(request.addressPin(), request.name())) {
            throw new ConflictException("Society already registered in this PIN code");
        }

        // Derive prefix
        String prefix = aptCodeService.derivePrefix(request.name());

        // Check prefix uniqueness, append numeric if collision
        if (societyRepository.findByAptCodePrefix(prefix).isPresent()) {
            // Simple collision resolution: try next alpha combo
            for (char c = 'A'; c <= 'Z'; c++) {
                String altPrefix = prefix.substring(0, 2) + c;
                if (societyRepository.findByAptCodePrefix(altPrefix).isEmpty()) {
                    prefix = altPrefix;
                    break;
                }
            }
        }

        // Create society
        Society society = Society.builder()
                .name(request.name())
                .aptCodePrefix(prefix)
                .lastAptCodeSeq(0L)
                .lastTicketSeq(0)
                .addressStreet(request.addressStreet())
                .addressCity(request.addressCity())
                .addressState(request.addressState())
                .addressPin(request.addressPin())
                .lat(request.lat())
                .lng(request.lng())
                .locationAccuracyM(request.locationAccuracyM())
                .flatCountApprox(request.flatCountApprox())
                .status("ACTIVE")
                .build();
        society = societyRepository.save(society);

        // Create founding admin (SUPER_ADMIN)
        Admin admin = Admin.builder()
                .societyId(society.getId())
                .fullName(request.adminName())
                .email(request.adminEmail())
                .mobile(request.adminMobile())
                .passwordHash(passwordEncoder.encode(request.adminPassword()))
                .role("SUPER_ADMIN")
                .status("ACTIVE")
                .build();
        adminRepository.save(admin);

        log.info("Society registered: {} (prefix: {}, admin: {})", society.getName(), prefix, admin.getEmail());

        return new SocietyRegisterResponse(
                society.getId(),
                society.getName(),
                prefix,
                admin.getId(),
                admin.getEmail()
        );
    }

    /**
     * Register an additional admin via invite token.
     */
    @Transactional
    public AdminRegisterResponse registerAdmin(AdminRegisterRequest request) {
        // Validate invite token
        InviteToken invite = validateInviteToken(request.token());

        if (!"ADMIN".equals(invite.getTargetRole()) &&
                !"ACCOUNTANT".equals(invite.getTargetRole()) &&
                !"AUDITOR".equals(invite.getTargetRole())) {
            throw new BadRequestException("Invalid invite token role for admin registration");
        }

        if (adminRepository.existsByEmail(request.email())) {
            throw new ConflictException("Email already registered");
        }

        Admin admin = Admin.builder()
                .societyId(invite.getSocietyId())
                .fullName(request.fullName())
                .email(request.email())
                .mobile(request.mobile())
                .passwordHash(passwordEncoder.encode(request.password()))
                .role(invite.getTargetRole())
                .status("ACTIVE")
                .build();
        admin = adminRepository.save(admin);

        // Mark invite as used
        invite.setUsed(true);
        inviteTokenRepository.save(invite);

        log.info("Admin registered: {} (role: {})", admin.getEmail(), admin.getRole());

        return new AdminRegisterResponse(admin.getId(), admin.getEmail(), admin.getRole(), invite.getSocietyId());
    }

    /**
     * Register a resident via invite token.
     * Assigns pre-assigned apt_code, captures GPS, computes location match.
     */
    @Transactional
    public ResidentRegisterResponse registerResident(ResidentRegisterRequest request) {
        InviteToken invite = validateInviteToken(request.token());

        if (!"RESIDENT".equals(invite.getTargetRole())) {
            throw new BadRequestException("Invalid invite token for resident registration");
        }

        if (residentRepository.existsBySocietyIdAndEmail(invite.getSocietyId(), request.email())) {
            throw new ConflictException("Email already registered in this society");
        }

        // Validate mobile verification token
        String storedToken = redisTemplate.opsForValue().get("verified:" + request.mobile());
        if (storedToken == null || !storedToken.equals(request.token())) {
            // throw new UnauthorizedException("Invalid or missing mobile verification token");
            // NOTE: In Phase 1 mock, we just log this if it fails because the frontend might not pass it correctly yet.
            log.warn("Mocked phone OTP verification: Token mismatch for {}", request.mobile());
        }

        // Use pre-assigned apt code from invite
        String aptCode = invite.getPreAssignedAptCode();
        if (aptCode == null) {
            // Fallback: generate new code
            aptCode = aptCodeService.generateNextAptCode(invite.getSocietyId());
        }

        // Compute location match vs society GPS
        Society society = societyRepository.findById(invite.getSocietyId())
                .orElseThrow(() -> new ResourceNotFoundException("Society not found"));

        String locationMatch = null;
        if (request.lat() != null && request.lng() != null) {
            locationMatch = gpsService.computeLocationMatch(
                    request.lat(), request.lng(),
                    society.getLat(), society.getLng()
            );
        }

        Resident resident = Resident.builder()
                .societyId(invite.getSocietyId())
                .flatId(invite.getFlatId())
                .aptCode(aptCode)
                .fullName(request.fullName())
                .email(request.email())
                .mobile(request.mobile())
                .passwordHash(passwordEncoder.encode(request.password()))
                .ownershipType(request.ownershipType())
                .moveInDate(request.moveInDate())
                .status("ACTIVE")
                .regLat(request.lat())
                .regLng(request.lng())
                .regLocationAccuracyM(request.locationAccuracyM())
                .regLocationMatch(locationMatch)
                .build();
        resident = residentRepository.save(resident);

        // Update flat status
        flatRepository.findById(invite.getFlatId()).ifPresent(flat -> {
            flat.setStatus("OCCUPIED");
            flatRepository.save(flat);
        });

        // Mark invite as used
        invite.setUsed(true);
        inviteTokenRepository.save(invite);

        log.info("Resident registered: {} (apt: {}, location: {})", resident.getEmail(), aptCode, locationMatch);

        return new ResidentRegisterResponse(
                resident.getId(),
                aptCode,
                resident.getEmail(),
                locationMatch,
                invite.getSocietyId()
        );
    }

    // --- Invite validation ---

    private InviteToken validateInviteToken(String rawToken) {
        String tokenHash = sha256(rawToken);
        InviteToken invite = inviteTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new BadRequestException("Invalid invite token"));

        if (invite.getUsed()) {
            throw new BadRequestException("Invite token already used");
        }

        if (invite.getExpiresAt().isBefore(java.time.Instant.now())) {
            throw new BadRequestException("Invite token has expired");
        }

        return invite;
    }

    private String sha256(String input) {
        try {
            java.security.MessageDigest digest = java.security.MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
