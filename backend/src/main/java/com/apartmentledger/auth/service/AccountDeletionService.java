package com.apartmentledger.auth.service;

import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Lets a signed-in user delete their own account.
 *
 * This is an accounting system, so nothing financial is deleted. Bills, payments and ledger entries
 * stay and keep pointing at the same row; the person is anonymized instead: name, email, mobile,
 * password and registration location are replaced or cleared, the account is made INACTIVE and
 * every refresh token is revoked. The flat's apartment code is kept because it appears on receipts
 * and the ledger (it identifies a flat, not a person).
 *
 * The status column only allows ACTIVE and INACTIVE, so a deleted account is recognised by its
 * email ending in {@link #DELETED_EMAIL_DOMAIN}.
 */
@Service
@RequiredArgsConstructor
public class AccountDeletionService {

    public static final String DELETED_EMAIL_DOMAIN = "@deleted.invalid";
    static final String DELETED_NAME = "Deleted user";
    static final String DELETED_MOBILE = "deleted";
    /** Razorpay checkout window: an order created this recently may still be paid. */
    private static final long OPEN_ORDER_MINUTES = 30;
    /** A payment confirmed this recently may still be sending receipts and notifications. */
    private static final long RECENT_PAYMENT_MINUTES = 5;
    private static final List<String> MANAGING_ROLES = List.of("ADMIN", "SUPER_ADMIN");

    private final AdminRepository adminRepository;
    private final ResidentRepository residentRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final com.apartmentledger.operations.repository.DeviceTokenRepository deviceTokenRepository;
    private final PaymentRepository paymentRepository;
    private final PaymentOrderRepository paymentOrderRepository;
    private final PasswordEncoder passwordEncoder;
    private final com.apartmentledger.auth.repository.FlatRepository flatRepository;

    @Auditable(module = "ACCOUNT", action = "DELETE_ACCOUNT")
    @Transactional
    public void deleteAccount(UUID userId, String userType, String password) {
        if ("ADMIN".equals(userType)) {
            deleteAdmin(userId, password);
        } else {
            deleteResident(userId, password);
        }
        refreshTokenRepository.revokeAllByUserId(userId);
        deviceTokenRepository.deleteAllByUserId(userId);
    }

    private void deleteAdmin(UUID userId, String password) {
        Admin admin = adminRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
        requirePassword(password, admin.getPasswordHash());
        if (!"ACTIVE".equals(admin.getStatus())) {
            throw new BadRequestException("This account is already closed");
        }
        if (MANAGING_ROLES.contains(admin.getRole())
                && adminRepository.countBySocietyIdAndStatusAndRoleIn(admin.getSocietyId(), "ACTIVE", MANAGING_ROLES) <= 1) {
            throw new BadRequestException(
                    "You are the last admin of this society. Invite another admin before deleting your account.");
        }
        admin.setFullName(DELETED_NAME);
        admin.setEmail(deletedEmail(admin.getId()));
        admin.setMobile(DELETED_MOBILE);
        admin.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        admin.setStatus("INACTIVE");
        adminRepository.save(admin);
        if ("SUPER_ADMIN".equals(admin.getRole())) {
            handOverSuperAdmin(admin.getSocietyId());
        }
    }

    /**
     * Some actions are only for a SUPER_ADMIN and no invite can create one, so a society must not lose its last:
     * the longest-serving active ADMIN takes over. There is one, or the account could not have been deleted.
     */
    private void handOverSuperAdmin(UUID societyId) {
        List<Admin> active = adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", MANAGING_ROLES);
        if (active.stream().anyMatch(a -> "SUPER_ADMIN".equals(a.getRole()))) {
            return;
        }
        active.stream().min(java.util.Comparator.comparing(Admin::getCreatedAt)).ifPresent(next -> {
            next.setRole("SUPER_ADMIN");
            adminRepository.save(next);
        });
    }

    private void deleteResident(UUID userId, String password) {
        Resident resident = residentRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found"));
        requirePassword(password, resident.getPasswordHash());
        if (!"ACTIVE".equals(resident.getStatus())) {
            throw new BadRequestException("This account is already closed");
        }
        ZonedDateTime now = ZonedDateTime.now();
        if (paymentOrderRepository.existsByFlatIdAndStatusAndCreatedAtAfter(
                    resident.getFlatId(), "CREATED", now.minusMinutes(OPEN_ORDER_MINUTES))
                || paymentRepository.existsByFlatIdAndStatusAndCreatedAtAfter(
                    resident.getFlatId(), "CONFIRMED", now.minusMinutes(RECENT_PAYMENT_MINUTES))) {
            throw new BadRequestException(
                    "A payment for your flat is still being confirmed. Try again once it has completed.");
        }
        if (paymentRepository.existsByFlatIdAndStatus(resident.getFlatId(), "SUBMITTED")) {
            throw new BadRequestException(
                    "A payment for your flat is waiting for the committee to confirm it. Try again after that.");
        }
        resident.setFullName(DELETED_NAME);
        resident.setEmail(deletedEmail(resident.getId()));
        resident.setMobile(DELETED_MOBILE);
        resident.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
        resident.setRegLat(null);
        resident.setRegLng(null);
        resident.setRegLocationAccuracyM(null);
        resident.setRegLocationMatch(null);
        resident.setStatus("INACTIVE");
        residentRepository.save(resident);
        flatRepository.markVacantIfEmpty(resident.getFlatId());
    }

    private void requirePassword(String given, String hash) {
        if (!passwordEncoder.matches(given, hash)) {
            throw new BadRequestException("Password is incorrect");
        }
    }

    static String deletedEmail(UUID id) {
        return "deleted-" + id + DELETED_EMAIL_DOMAIN;
    }
}
