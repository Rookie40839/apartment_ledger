package com.apartmentledger.auth.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.config.rls.SystemScope;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.entity.*;
import com.apartmentledger.auth.repository.*;
import com.apartmentledger.common.Emails;
import com.apartmentledger.common.HashUtils;
import com.apartmentledger.common.exception.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Service for managing invite tokens.
 * SUPER_ADMIN and ADMIN roles can create invites for residents and other admins.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InviteService {

    private final InviteTokenRepository inviteTokenRepository;
    private final FlatRepository flatRepository;
    private final SocietyRepository societyRepository;
    private final AptCodeService aptCodeService;

    private static final Set<String> VALID_ROLES = Set.of("RESIDENT", "ADMIN", "ACCOUNTANT", "AUDITOR");
    private static final long INVITE_EXPIRY_DAYS = 7;

    /**
     * Create an invite token for a target user.
     * For RESIDENT invites, flatId is required and an APT code is pre-assigned.
     */
    @Auditable(module = "PEOPLE", action = "CREATE_INVITE")
    @Transactional
    public InviteResponse createInvite(UUID societyId, CreateInviteRequest request) {
        // Validate target role
        if (!VALID_ROLES.contains(request.targetRole())) {
            throw new BadRequestException("Invalid target role. Must be one of: " + VALID_ROLES);
        }

        // For resident invites, flat is required
        if ("RESIDENT".equals(request.targetRole())) {
            if (request.flatId() == null) {
                throw new BadRequestException("flatId is required for RESIDENT invites");
            }
            Flat flat = flatRepository.findById(request.flatId())
                    .orElseThrow(() -> new ResourceNotFoundException("Flat not found"));
            if (!flat.getSocietyId().equals(societyId)) {
                throw new ForbiddenException("Flat does not belong to your society");
            }
        }

        // Generate raw token and hash
        String rawToken = UUID.randomUUID().toString();
        String tokenHash = HashUtils.sha256(rawToken);

        // Pre-assign APT code for resident invites
        String preAssignedAptCode = null;
        if ("RESIDENT".equals(request.targetRole())) {
            preAssignedAptCode = aptCodeService.generateNextAptCode(societyId);
        }

        InviteToken invite = InviteToken.builder()
                .societyId(societyId)
                .flatId(request.flatId())
                .targetRole(request.targetRole())
                .preAssignedAptCode(preAssignedAptCode)
                .email(request.email())
                .tokenHash(tokenHash)
                .expiresAt(Instant.now().plus(INVITE_EXPIRY_DAYS, ChronoUnit.DAYS))
                .used(false)
                .build();
        invite = inviteTokenRepository.save(invite);

        // Determine the registration path
        String path = "RESIDENT".equals(request.targetRole())
                ? "/register/resident"
                : "/register/admin";
        String inviteUrl = path + "?token=" + rawToken;

        // Look up flat number for response
        String flatNumber = null;
        if (request.flatId() != null) {
            flatNumber = flatRepository.findById(request.flatId())
                    .map(Flat::getFlatNumber)
                    .orElse(null);
        }

        log.info("Invite created for {} (role: {}, society: {})", com.apartmentledger.common.Emails.mask(request.email()), request.targetRole(), societyId);

        return new InviteResponse(
                invite.getId(),
                invite.getEmail(),
                invite.getTargetRole(),
                invite.getFlatId(),
                flatNumber,
                preAssignedAptCode,
                rawToken,
                inviteUrl,
                invite.getUsed(),
                invite.getExpiresAt(),
                invite.getCreatedAt()
        );
    }

    /**
     * List all invites for a society.
     */
    @Transactional(readOnly = true)
    public List<InviteResponse> listInvites(UUID societyId) {
        List<InviteToken> invites = inviteTokenRepository.findBySocietyIdOrderByCreatedAtDesc(societyId);

        return invites.stream().map(invite -> {
            String flatNumber = null;
            if (invite.getFlatId() != null) {
                flatNumber = flatRepository.findById(invite.getFlatId())
                        .map(Flat::getFlatNumber)
                        .orElse(null);
            }
            return new InviteResponse(
                    invite.getId(),
                    invite.getEmail(),
                    invite.getTargetRole(),
                    invite.getFlatId(),
                    flatNumber,
                    invite.getPreAssignedAptCode(),
                    null,  // rawToken not available after creation
                    null,  // inviteUrl not available after creation
                    invite.getUsed(),
                    invite.getExpiresAt(),
                    invite.getCreatedAt()
            );
        }).collect(Collectors.toList());
    }

    /**
     * Revoke an unused invite.
     */
    @Auditable(module = "PEOPLE", action = "REVOKE_INVITE")
    @Transactional
    public void revokeInvite(UUID societyId, UUID inviteId) {
        InviteToken invite = inviteTokenRepository.findById(inviteId)
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));

        if (!invite.getSocietyId().equals(societyId)) {
            throw new ForbiddenException("Invite does not belong to your society");
        }

        if (invite.getUsed()) {
            throw new BadRequestException("Cannot revoke an already used invite");
        }

        inviteTokenRepository.delete(invite);
        log.info("Invite revoked: {} (role: {})", com.apartmentledger.common.Emails.mask(invite.getEmail()), invite.getTargetRole());
    }

    @Transactional(readOnly = true)
    @SystemScope
    public InviteInfoResponse getPublicInviteInfo(String rawToken) {
        InviteToken invite = usableInvite(rawToken);
        String societyName = societyRepository.findById(invite.getSocietyId())
                .map(Society::getName)
                .orElse(null);
        String flatNumber = invite.getFlatId() != null
                ? flatRepository.findById(invite.getFlatId()).map(Flat::getFlatNumber).orElse(null)
                : null;
        return new InviteInfoResponse(societyName, flatNumber, invite.getTargetRole(), Emails.mask(invite.getEmail()));
    }

    /** The full invited address, for sending it a code. Never returned to the caller, who only holds the link. */
    @Transactional(readOnly = true)
    @SystemScope
    public String invitedEmail(String rawToken) {
        return Emails.normalize(usableInvite(rawToken).getEmail());
    }

    private InviteToken usableInvite(String rawToken) {
        String tokenHash = HashUtils.sha256(rawToken);
        InviteToken invite = inviteTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> new ResourceNotFoundException("Invite not found"));
        if (Boolean.TRUE.equals(invite.getUsed()) || invite.getExpiresAt().isBefore(Instant.now())) {
            throw new BadRequestException("Invite is expired or already used");
        }
        return invite;
    }

}
