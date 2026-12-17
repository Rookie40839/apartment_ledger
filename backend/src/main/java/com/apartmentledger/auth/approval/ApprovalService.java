package com.apartmentledger.auth.approval;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.entity.Society;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.auth.repository.SocietyRepository;
import com.apartmentledger.auth.service.GpsService;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.config.rls.SystemScope;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * FT5: approving registrations that failed the location check. A society's ADMIN/SUPER_ADMIN
 * decides on its residents and admins (society from the JWT); a platform admin decides on new
 * societies (system scope, PLATFORM_ADMIN role only).
 */
@Service
@RequiredArgsConstructor
public class ApprovalService {

    public static final String PENDING = "PENDING_APPROVAL";
    static final List<String> APPROVER_ROLES = List.of("SUPER_ADMIN", "ADMIN");

    private final ResidentRepository residentRepository;
    private final AdminRepository adminRepository;
    private final SocietyRepository societyRepository;
    private final FlatRepository flatRepository;
    private final GpsService gpsService;
    private final ApprovalMailer mailer;

    /** One registration waiting in a society. distanceM and accuracyM are null when unknown. */
    public record PendingRegistration(String type, UUID id, String fullName, String email, String mobile, String role,
                                      String aptCode, UUID flatId, Instant registeredAt, Long distanceM, Integer accuracyM) {}

    /** A society waiting for a platform admin, with its founding admin. */
    public record PendingSociety(UUID id, String name, String addressStreet, String addressCity, String addressState,
                                 String addressPin, BigDecimal lat, BigDecimal lng, Integer locationAccuracyM,
                                 Integer flatCountApprox, Instant registeredAt, String adminName, String adminEmail,
                                 String adminMobile) {}

    /** The outcome of a decision. getId() lets the audit log record which registration it was. */
    public record Decision(String type, UUID id, String status) {
        public UUID getId() {
            return id;
        }
    }

    // ---- society approvers ----

    @Transactional(readOnly = true)
    public List<PendingRegistration> pending(UUID societyId) {
        Society society = societyRepository.findById(societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Society not found"));
        List<PendingRegistration> out = new ArrayList<>();
        for (Resident r : residentRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(societyId, PENDING)) {
            out.add(new PendingRegistration("RESIDENT", r.getId(), r.getFullName(), r.getEmail(), r.getMobile(), "RESIDENT",
                    r.getAptCode(), r.getFlatId(), r.getCreatedAt(), distance(r.getRegLat(), r.getRegLng(), society),
                    r.getRegLocationAccuracyM()));
        }
        for (Admin a : adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(societyId, PENDING)) {
            out.add(new PendingRegistration("ADMIN", a.getId(), a.getFullName(), a.getEmail(), a.getMobile(), a.getRole(),
                    null, null, a.getCreatedAt(), distance(a.getRegLat(), a.getRegLng(), society), a.getRegLocationAccuracyM()));
        }
        out.sort(Comparator.comparing(PendingRegistration::registeredAt, Comparator.nullsLast(Comparator.naturalOrder())));
        return out;
    }

    private Long distance(BigDecimal lat, BigDecimal lng, Society society) {
        if (lat == null || lng == null || society.getLat() == null || society.getLng() == null) {
            return null;
        }
        return Math.round(gpsService.calculateDistanceMetres(lat, lng, society.getLat(), society.getLng()));
    }

    @Auditable(module = "AUTH", action = "APPROVE_REGISTRATION")
    @Transactional
    public Decision approve(UUID societyId, String type, UUID id, UUID approverId) {
        return decide(societyId, type, id, approverId, true, null);
    }

    @Auditable(module = "AUTH", action = "REJECT_REGISTRATION")
    @Transactional
    public Decision reject(UUID societyId, String type, UUID id, UUID approverId, String reason) {
        return decide(societyId, type, id, approverId, false, requireReason(reason));
    }

    private Decision decide(UUID societyId, String type, UUID id, UUID approverId, boolean approve, String reason) {
        requireActiveApprover(societyId, approverId);
        String kind = type == null ? "" : type.trim().toUpperCase(Locale.ROOT);
        String status = approve ? "ACTIVE" : "REJECTED";
        String societyName = societyRepository.findById(societyId).map(Society::getName).orElse("your society");
        switch (kind) {
            case "RESIDENT" -> {
                Resident r = residentRepository.findByIdAndSocietyId(id, societyId)
                        .orElseThrow(() -> new ResourceNotFoundException("Registration not found"));
                requirePending(r.getStatus());
                r.setStatus(status);
                r.setRejectionReason(reason);
                r.setDecidedBy(approverId);
                r.setDecidedAt(Instant.now());
                residentRepository.save(r);
                if (approve) {
                    // The flat is occupied only once its resident is approved.
                    flatRepository.findById(r.getFlatId())
                            .filter(f -> societyId.equals(f.getSocietyId()))
                            .ifPresent(f -> {
                                f.setStatus("OCCUPIED");
                                flatRepository.save(f);
                            });
                }
                notifyPerson(r.getEmail(), societyName, approve, reason);
                return new Decision("RESIDENT", r.getId(), status);
            }
            case "ADMIN" -> {
                Admin a = adminRepository.findByIdAndSocietyId(id, societyId)
                        .orElseThrow(() -> new ResourceNotFoundException("Registration not found"));
                requirePending(a.getStatus());
                a.setStatus(status);
                a.setRejectionReason(reason);
                a.setDecidedBy(approverId);
                a.setDecidedAt(Instant.now());
                adminRepository.save(a);
                notifyPerson(a.getEmail(), societyName, approve, reason);
                return new Decision("ADMIN", a.getId(), status);
            }
            default -> throw new BadRequestException("type must be resident or admin");
        }
    }

    // ---- platform admins ----

    @Transactional(readOnly = true)
    @SystemScope
    public List<PendingSociety> pendingSocieties() {
        List<PendingSociety> out = new ArrayList<>();
        for (Society s : societyRepository.findByStatusOrderByCreatedAtAsc(PENDING)) {
            Admin founder = adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(s.getId(), PENDING).stream()
                    .filter(a -> "SUPER_ADMIN".equals(a.getRole())).findFirst().orElse(null);
            out.add(new PendingSociety(s.getId(), s.getName(), s.getAddressStreet(), s.getAddressCity(), s.getAddressState(),
                    s.getAddressPin(), s.getLat(), s.getLng(), s.getLocationAccuracyM(), s.getFlatCountApprox(),
                    s.getCreatedAt(), founder == null ? null : founder.getFullName(),
                    founder == null ? null : founder.getEmail(), founder == null ? null : founder.getMobile()));
        }
        return out;
    }

    @Auditable(module = "PLATFORM", action = "APPROVE_SOCIETY")
    @Transactional
    @SystemScope
    public Decision approveSociety(UUID societyId, UUID platformAdminId) {
        return decideSociety(societyId, platformAdminId, true, null);
    }

    @Auditable(module = "PLATFORM", action = "REJECT_SOCIETY")
    @Transactional
    @SystemScope
    public Decision rejectSociety(UUID societyId, UUID platformAdminId, String reason) {
        return decideSociety(societyId, platformAdminId, false, requireReason(reason));
    }

    private Decision decideSociety(UUID societyId, UUID platformAdminId, boolean approve, String reason) {
        Society society = societyRepository.findByIdForUpdate(societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Society not found"));
        requirePending(society.getStatus());
        String status = approve ? "ACTIVE" : "REJECTED";
        Instant now = Instant.now();
        society.setStatus(status);
        society.setRejectionReason(reason);
        society.setDecidedBy(platformAdminId);
        society.setDecidedAt(now);
        societyRepository.save(society);
        // The founding admin waited with the society; they share its fate.
        for (Admin a : adminRepository.findBySocietyIdAndStatusOrderByCreatedAtAsc(societyId, PENDING)) {
            a.setStatus(status);
            a.setRejectionReason(reason);
            a.setDecidedBy(platformAdminId);
            a.setDecidedAt(now);
            adminRepository.save(a);
            notifyPerson(a.getEmail(), society.getName(), approve, reason);
        }
        return new Decision("SOCIETY", society.getId(), status);
    }

    // ---- helpers ----

    /** A token outlives a role change or a deactivation by a few minutes, so the approver's row is checked too (W6). */
    private void requireActiveApprover(UUID societyId, UUID approverId) {
        adminRepository.findByIdAndSocietyId(approverId, societyId)
                .filter(a -> "ACTIVE".equals(a.getStatus()) && APPROVER_ROLES.contains(a.getRole()))
                .orElseThrow(() -> new ForbiddenException("Only an active admin of the society can decide registrations"));
    }

    private static void requirePending(String status) {
        if (!PENDING.equals(status)) {
            throw new ConflictException("This registration has already been decided");
        }
    }

    private static String requireReason(String reason) {
        String clean = reason == null ? "" : reason.trim();
        if (clean.isEmpty() || clean.length() > 500) {
            throw new BadRequestException("Give a reason of 1 to 500 characters");
        }
        return clean;
    }

    private void notifyPerson(String email, String societyName, boolean approved, String reason) {
        if (approved) {
            mailer.approved(email, societyName);
        } else {
            mailer.rejected(email, societyName, reason);
        }
    }
}
