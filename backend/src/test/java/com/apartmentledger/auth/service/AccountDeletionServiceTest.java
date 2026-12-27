package com.apartmentledger.auth.service;

import com.apartmentledger.accounting.repository.PaymentOrderRepository;
import com.apartmentledger.accounting.repository.PaymentRepository;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.math.BigDecimal;
import java.time.ZonedDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AccountDeletionServiceTest {

    @Mock private AdminRepository adminRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private com.apartmentledger.operations.repository.DeviceTokenRepository deviceTokenRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private PaymentOrderRepository paymentOrderRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private com.apartmentledger.auth.repository.FlatRepository flatRepository;
    @InjectMocks private AccountDeletionService service;

    private Admin admin(String role, String status) {
        Admin a = new Admin();
        a.setId(UUID.randomUUID());
        a.setSocietyId(UUID.randomUUID());
        a.setFullName("Real Name");
        a.setEmail("real@example.com");
        a.setMobile("9999999999");
        a.setPasswordHash("hash");
        a.setRole(role);
        a.setStatus(status);
        return a;
    }

    private Resident resident(String status) {
        Resident r = new Resident();
        r.setId(UUID.randomUUID());
        r.setSocietyId(UUID.randomUUID());
        r.setFlatId(UUID.randomUUID());
        r.setAptCode("APT-001");
        r.setFullName("Real Name");
        r.setEmail("real@example.com");
        r.setMobile("9999999999");
        r.setPasswordHash("hash");
        r.setStatus(status);
        r.setRegLat(new BigDecimal("17.3850000"));
        r.setRegLng(new BigDecimal("78.4867000"));
        r.setRegLocationAccuracyM(12);
        r.setRegLocationMatch("GREEN");
        return r;
    }

    @Test
    void residentIsAnonymizedAndTokensRevoked() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("random-hash");

        service.deleteAccount(r.getId(), "RESIDENT", "pw");

        assertEquals("Deleted user", r.getFullName());
        assertEquals("deleted-" + r.getId() + "@deleted.invalid", r.getEmail());
        assertEquals("deleted", r.getMobile());
        assertEquals("random-hash", r.getPasswordHash());
        assertEquals("INACTIVE", r.getStatus());
        assertNull(r.getRegLat());
        assertNull(r.getRegLng());
        assertNull(r.getRegLocationAccuracyM());
        assertNull(r.getRegLocationMatch());
        assertEquals("APT-001", r.getAptCode(), "the flat's code stays: it is on receipts and the ledger");
        verify(residentRepository).save(r);
        verify(refreshTokenRepository).revokeAllByUserId(r.getId());
    }

    @Test
    void wrongPasswordChangesNothing() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("nope", "hash")).thenReturn(false);

        assertThrows(BadRequestException.class, () -> service.deleteAccount(r.getId(), "RESIDENT", "nope"));

        assertEquals("Real Name", r.getFullName());
        verify(residentRepository, never()).save(any());
        verify(refreshTokenRepository, never()).revokeAllByUserId(any());
    }

    /** The order repository answers like the database would for one order created at {@code createdAt}. */
    private void openOrderCreatedAt(Resident r, ZonedDateTime createdAt) {
        when(paymentOrderRepository.existsByFlatIdAndStatusAndCreatedAtAfter(eq(r.getFlatId()), eq("CREATED"), any(ZonedDateTime.class)))
                .thenAnswer(i -> createdAt.isAfter(i.getArgument(2)));
    }

    @Test
    void residentWithRecentOpenOrderIsBlocked() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        openOrderCreatedAt(r, ZonedDateTime.now().minusMinutes(10));

        BadRequestException e = assertThrows(BadRequestException.class,
                () -> service.deleteAccount(r.getId(), "RESIDENT", "pw"));

        assertTrue(e.getMessage().contains("payment"));
        verify(residentRepository, never()).save(any());
    }

    @Test
    void residentWithAPaymentWaitingForConfirmationIsBlocked() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        when(paymentRepository.existsByFlatIdAndStatus(r.getFlatId(), "SUBMITTED")).thenReturn(true);

        BadRequestException e = assertThrows(BadRequestException.class,
                () -> service.deleteAccount(r.getId(), "RESIDENT", "pw"));

        assertTrue(e.getMessage().contains("confirm"));
        verify(residentRepository, never()).save(any());
    }

    @Test
    void residentWithOldOpenOrderCanDelete() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("random-hash");
        openOrderCreatedAt(r, ZonedDateTime.now().minusMinutes(45));

        service.deleteAccount(r.getId(), "RESIDENT", "pw");

        assertEquals("INACTIVE", r.getStatus());
    }

    @Test
    void residentWithPaymentConfirmedMomentsAgoIsBlocked() {
        Resident r = resident("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        ZonedDateTime confirmedAt = ZonedDateTime.now().minusMinutes(2);
        when(paymentRepository.existsByFlatIdAndStatusAndCreatedAtAfter(eq(r.getFlatId()), eq("CONFIRMED"), any(ZonedDateTime.class)))
                .thenAnswer(i -> confirmedAt.isAfter(i.getArgument(2)));

        assertThrows(BadRequestException.class, () -> service.deleteAccount(r.getId(), "RESIDENT", "pw"));
        verify(residentRepository, never()).save(any());
    }

    @Test
    void closedAccountCannotBeDeletedAgain() {
        Resident r = resident("INACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);

        assertThrows(BadRequestException.class, () -> service.deleteAccount(r.getId(), "RESIDENT", "pw"));
        verify(residentRepository, never()).save(any());
    }

    @Test
    void lastAdminCannotDeleteThemselves() {
        Admin a = admin("ADMIN", "ACTIVE");
        when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        when(adminRepository.countBySocietyIdAndStatusAndRoleIn(eq(a.getSocietyId()), eq("ACTIVE"), anyCollection()))
                .thenReturn(1L);

        BadRequestException e = assertThrows(BadRequestException.class,
                () -> service.deleteAccount(a.getId(), "ADMIN", "pw"));

        assertTrue(e.getMessage().contains("last admin"));
        assertEquals("ACTIVE", a.getStatus());
        verify(adminRepository, never()).save(any());
    }

    @Test
    void adminWithAnotherAdminCanDelete() {
        Admin a = admin("SUPER_ADMIN", "ACTIVE");
        when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));
        when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
        when(passwordEncoder.encode(anyString())).thenReturn("random-hash");
        when(adminRepository.countBySocietyIdAndStatusAndRoleIn(eq(a.getSocietyId()), eq("ACTIVE"), anyCollection()))
                .thenReturn(2L);

        service.deleteAccount(a.getId(), "ADMIN", "pw");

        assertEquals("INACTIVE", a.getStatus());
        assertEquals("Deleted user", a.getFullName());
        assertTrue(a.getEmail().endsWith("@deleted.invalid"));
        verify(refreshTokenRepository).revokeAllByUserId(a.getId());
    }

    @Test
    void accountantAndAuditorAreNotCountedAsLastAdmin() {
        for (String role : new String[]{"ACCOUNTANT", "AUDITOR"}) {
            Admin a = admin(role, "ACTIVE");
            when(adminRepository.findById(a.getId())).thenReturn(Optional.of(a));
            when(passwordEncoder.matches("pw", "hash")).thenReturn(true);
            when(passwordEncoder.encode(anyString())).thenReturn("random-hash");

            service.deleteAccount(a.getId(), "ADMIN", "pw");

            assertEquals("INACTIVE", a.getStatus(), role);
        }
        verify(adminRepository, never()).countBySocietyIdAndStatusAndRoleIn(any(), anyString(), anyCollection());
    }
}
