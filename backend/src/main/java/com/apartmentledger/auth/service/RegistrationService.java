package com.apartmentledger.auth.service;

import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.*;
import com.apartmentledger.auth.repository.*;
import com.apartmentledger.accounting.entity.ExpenseCategory;
import com.apartmentledger.accounting.repository.ExpenseCategoryRepository;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.common.exception.*;
import com.apartmentledger.config.rls.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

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
    private final ExpenseCategoryRepository expenseCategoryRepository;
    private final com.apartmentledger.auth.verification.MobileVerificationService mobileVerificationService;
    private final EmailVerificationService emailVerificationService;

    // Default expense categories seeded for every newly registered society (EX-002).
    private static final List<String> DEFAULT_EXPENSE_CATEGORIES = List.of(
            "Security Salary", "Electricity", "Water", "Cleaning", "Repairs", "Miscellaneous"
    );

    /**
     * Register a new society + founding admin in a single transaction.
     * Derives apt_code_prefix from society name.
     */
    @Transactional
    @SystemScope
    public SocietyRegisterResponse registerSociety(SocietyRegisterRequest request) {
        // Check duplicate
        if (societyRepository.existsByPinAndName(request.addressPin(), request.name())) {
            throw new ConflictException("Society already registered in this PIN code");
        }
        emailVerificationService.requireVerified(request.adminEmail(), request.emailVerificationToken());
        requireEmailUnused(request.adminEmail());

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

        // All tables carrying society_id (including `admins`) have FORCE ROW LEVEL
        // SECURITY enabled (V9__enable_rls.sql), requiring app.current_society_id to
        // be set on the session before any insert/select will be permitted — even for
        // the table owner. Registration is a public, unauthenticated endpoint, so
        // JwtAuthFilter never runs and never sets that tenant context. Without setting
        // it explicitly here, the very next insert (the founding admin) is rejected by
        // Postgres as an RLS violation and the whole transaction rolls back — which is
        // why society registration failed unconditionally before this fix.
        TenantContext.setTenantId(society.getId().toString());
        try {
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

            seedDefaultExpenseCategories(society.getId());

            log.info("Society registered: {} (prefix: {}, admin: {})", society.getName(), prefix, admin.getEmail());

            return new SocietyRegisterResponse(
                    society.getId(),
                    society.getName(),
                    prefix,
                    admin.getId(),
                    admin.getEmail()
            );
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * Seed the default expense categories (EX-002) for a newly registered society so
     * the Expenses screen has real category IDs to record against from day one.
     */
    private void seedDefaultExpenseCategories(java.util.UUID societyId) {
        for (String name : DEFAULT_EXPENSE_CATEGORIES) {
            ExpenseCategory category = new ExpenseCategory();
            category.setSocietyId(societyId);
            category.setName(name);
            category.setIsDefault(true);
            expenseCategoryRepository.save(category);
        }
    }

    /**
     * Register an additional admin via invite token.
     */
    @Transactional
    @SystemScope
    public AdminRegisterResponse registerAdmin(AdminRegisterRequest request) {
        // Validate invite token
        InviteToken invite = validateInviteToken(request.token());

        if (!"ADMIN".equals(invite.getTargetRole()) &&
                !"ACCOUNTANT".equals(invite.getTargetRole()) &&
                !"AUDITOR".equals(invite.getTargetRole())) {
            throw new BadRequestException("Invalid invite token role for admin registration");
        }

        mobileVerificationService.requireVerified(request.mobile(), request.mobileVerificationToken());
        emailVerificationService.requireVerified(request.email(), request.emailVerificationToken());
        requireEmailUnused(request.email());

        // See the comment in registerSociety(): every table with society_id (admins
        // included) enforces RLS, and this endpoint is unauthenticated, so the tenant
        // context has to be set explicitly here before the insert.
        TenantContext.setTenantId(invite.getSocietyId().toString());
        try {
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
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * Register a resident via invite token.
     * Assigns pre-assigned apt_code, captures GPS, computes location match.
     */
    @Transactional
    @SystemScope
    public ResidentRegisterResponse registerResident(ResidentRegisterRequest request) {
        InviteToken invite = validateInviteToken(request.token());

        if (!"RESIDENT".equals(invite.getTargetRole())) {
            throw new BadRequestException("Invalid invite token for resident registration");
        }

        mobileVerificationService.requireVerified(request.mobile(), request.mobileVerificationToken());
        emailVerificationService.requireVerified(request.email(), request.emailVerificationToken());
        requireEmailUnused(request.email());

        // See the comment in registerSociety(): every table with society_id (residents,
        // flats included) enforces RLS, and this endpoint is unauthenticated, so the
        // tenant context has to be set explicitly here before any further queries.
        TenantContext.setTenantId(invite.getSocietyId().toString());
        try {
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
        } finally {
            TenantContext.clear();
        }
    }

    /**
     * One email = one account in the whole platform: refuse an email any admin or resident of any
     * society already has (registration runs in system scope, so every society is visible).
     */
    private void requireEmailUnused(String email) {
        if (adminRepository.existsByEmail(email) || residentRepository.existsByEmail(email)) {
            throw new ConflictException("Email already registered");
        }
    }

    // --- Invite validation ---

    /** Locks the invite row: a second registration with the same invite waits, then sees it used. */
    private InviteToken validateInviteToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new BadRequestException("Invalid invite token");
        }
        String tokenHash = HashUtils.sha256(rawToken);
        InviteToken invite = inviteTokenRepository.findByTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new BadRequestException("Invalid invite token"));

        if (invite.getUsed()) {
            throw new BadRequestException("Invite token already used");
        }

        if (invite.getExpiresAt().isBefore(java.time.Instant.now())) {
            throw new BadRequestException("Invite token has expired");
        }

        return invite;
    }
}
