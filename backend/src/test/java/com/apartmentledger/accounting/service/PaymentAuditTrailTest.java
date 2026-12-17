package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.PaymentActor;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.service.PaymentAuditTrail.Trail;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

/** V3: who entered and who confirmed, for every kind of payment. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class PaymentAuditTrailTest {

    @Mock private AdminRepository adminRepository;
    @Mock private ResidentRepository residentRepository;
    @InjectMocks private PaymentAuditTrail auditTrail;

    private final Admin accountant = admin("Asha Rao", "ACCOUNTANT");
    private final Admin chair = admin("Ravi Nair", "SUPER_ADMIN");
    private final Resident resident = new Resident();
    private final ZonedDateTime created = ZonedDateTime.parse("2026-12-01T10:00:00+05:30");
    private final ZonedDateTime reviewed = created.plusHours(5);

    @BeforeEach
    void people() {
        resident.setId(UUID.randomUUID());
        resident.setFullName("Meera Shah");
        when(adminRepository.findAllById(any())).thenReturn(List.of(accountant, chair));
        when(residentRepository.findAllById(any())).thenReturn(List.of(resident));
    }

    private static Admin admin(String name, String role) {
        Admin a = new Admin();
        a.setId(UUID.randomUUID());
        a.setFullName(name);
        a.setRole(role);
        return a;
    }

    private Payment payment(String method, String status) {
        Payment p = new Payment();
        p.setPaymentMethod(method);
        p.setStatus(status);
        p.setCreatedAt(created);
        return p;
    }

    private Payment submitted(String status) {
        Payment p = payment("UPI", status);
        p.setSubmittedBy(resident.getId());
        p.setSubmittedAt(created);
        return p;
    }

    private void check(Payment p, PaymentActor entered, PaymentActor confirmed, PaymentActor rejected) {
        Trail trail = auditTrail.of(List.of(p));
        assertEquals(entered, trail.enteredBy(p));
        assertEquals(confirmed, trail.confirmedBy(p));
        assertEquals(rejected, trail.rejectedBy(p));
    }

    private void review(Payment p, Admin by) {
        p.setReviewedBy(by.getId());
        p.setReviewedAt(reviewed);
    }

    @Test
    void aResidentsSubmission() {
        PaymentActor meera = new PaymentActor("Meera Shah", "RESIDENT", created);
        check(submitted("SUBMITTED"), meera, null, null);

        Payment confirmed = submitted("CONFIRMED");
        confirmed.setRecordedBy(chair.getId()); // set on confirm; the resident still entered it
        review(confirmed, chair);
        check(confirmed, meera, new PaymentActor("Ravi Nair", "SUPER_ADMIN", reviewed), null);

        Payment rejected = submitted("FAILED");
        review(rejected, accountant);
        check(rejected, meera, null, new PaymentActor("Asha Rao", "ACCOUNTANT", reviewed));
    }

    @Test
    void anOfflineEntryAndOneHeldForReview() {
        PaymentActor asha = new PaymentActor("Asha Rao", "ACCOUNTANT", created);
        Payment direct = payment("CASH", "CONFIRMED");
        direct.setRecordedBy(accountant.getId());
        review(direct, accountant);
        check(direct, asha, new PaymentActor("Asha Rao", "ACCOUNTANT", reviewed), null);

        Payment held = payment("CASH", "FLAGGED");
        held.setRecordedBy(accountant.getId());
        check(held, asha, null, null);
        held.setStatus("CONFIRMED");
        check(held, asha, null, null); // reviewed before reviewers were stored: not guessed
        review(held, chair);
        check(held, asha, new PaymentActor("Ravi Nair", "SUPER_ADMIN", reviewed), null);
    }

    @Test
    void theSystemsOwnPayments() {
        Payment online = payment("ONLINE", "CONFIRMED");
        online.setRazorpayPaymentId("pay_1");
        PaymentActor gateway = new PaymentActor("System (online payment)", null, created);
        check(online, gateway, gateway, null);

        Payment credit = payment("ADVANCE", "CONFIRMED");
        credit.setRecordedBy(accountant.getId()); // who ran the billing, not who entered a payment
        PaymentActor system = new PaymentActor("System (advance credit)", null, created);
        check(credit, system, system, null);
    }

    @Test
    void aPersonWhoIsGone() {
        Payment p = submitted("CONFIRMED");
        p.setSubmittedBy(UUID.randomUUID());
        p.setReviewedBy(UUID.randomUUID());
        Trail trail = auditTrail.of(List.of(p));
        assertEquals("Deleted user", trail.enteredBy(p).name());
        assertEquals("Deleted user", trail.confirmedBy(p).name());
        Payment unknown = payment("CASH", "CONFIRMED");
        assertNull(auditTrail.of(List.of(unknown)).enteredBy(unknown));
    }

    @Test
    void namesAreLoadedOnceForAWholePage() {
        List<Payment> page = java.util.stream.IntStream.range(0, 50).mapToObj(i -> {
            Payment p = submitted("CONFIRMED");
            review(p, i % 2 == 0 ? chair : accountant);
            return p;
        }).toList();
        Trail trail = auditTrail.of(page);
        page.forEach(trail::enteredBy);
        page.forEach(trail::confirmedBy);
        verify(adminRepository, times(1)).findAllById(any());
        verify(residentRepository, times(1)).findAllById(any());
    }
}
