package com.apartmentledger.accounting.service;

import com.apartmentledger.accounting.dto.PaymentActor;
import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import java.time.ZonedDateTime;
import java.util.Collection;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * V3: the one place that says who entered a payment and who confirmed or rejected it. It reports what is
 * stored; it does not require the two to be different people.
 */
@Service
@RequiredArgsConstructor
public class PaymentAuditTrail {

    static final String ONLINE = "System (online payment)";
    static final String ADVANCE = "System (advance credit)";
    /** A closed account is already renamed to this (AccountDeletionService); also used if the row is gone. */
    static final String DELETED = "Deleted user";

    private final AdminRepository adminRepository;
    private final ResidentRepository residentRepository;

    /** Loads the people behind these payments: one query for admins and one for residents, however many payments. */
    @Transactional(readOnly = true)
    public Trail of(Collection<Payment> payments) {
        return new Trail(
                adminRepository.findAllById(ids(payments.stream().flatMap(p -> Stream.of(p.getRecordedBy(), p.getReviewedBy()))))
                        .stream().collect(Collectors.toMap(Admin::getId, Function.identity())),
                residentRepository.findAllById(ids(payments.stream().map(Payment::getSubmittedBy)))
                        .stream().collect(Collectors.toMap(Resident::getId, Resident::getFullName)));
    }

    private static Collection<UUID> ids(Stream<UUID> ids) {
        return ids.filter(Objects::nonNull).collect(Collectors.toSet());
    }

    public static final class Trail {
        private final Map<UUID, Admin> admins;
        private final Map<UUID, String> residents;

        private Trail(Map<UUID, Admin> admins, Map<UUID, String> residents) {
            this.admins = admins;
            this.residents = residents;
        }

        /** Null only for an old payment whose recorder was never stored. */
        public PaymentActor enteredBy(Payment p) {
            if (p.getSubmittedBy() != null) {
                return new PaymentActor(residents.getOrDefault(p.getSubmittedBy(), DELETED), "RESIDENT", p.getSubmittedAt());
            }
            PaymentActor system = system(p);
            return system != null ? system : admin(p.getRecordedBy(), p.getCreatedAt());
        }

        /** Null unless CONFIRMED, and for an old payment whose reviewer was never stored. */
        public PaymentActor confirmedBy(Payment p) {
            if (!"CONFIRMED".equals(p.getStatus())) return null;
            PaymentActor reviewer = admin(p.getReviewedBy(), p.getReviewedAt());
            return reviewer != null ? reviewer : system(p);
        }

        /** Null unless FAILED, and for an old payment whose reviewer was never stored. */
        public PaymentActor rejectedBy(Payment p) {
            return "FAILED".equals(p.getStatus()) ? admin(p.getReviewedBy(), p.getReviewedAt()) : null;
        }

        private static PaymentActor system(Payment p) {
            if ("ADVANCE".equals(p.getPaymentMethod())) return new PaymentActor(ADVANCE, null, p.getCreatedAt());
            if (p.getRazorpayPaymentId() != null || "ONLINE".equals(p.getPaymentMethod())) {
                return new PaymentActor(ONLINE, null, p.getCreatedAt());
            }
            return null;
        }

        private PaymentActor admin(UUID id, ZonedDateTime at) {
            if (id == null) return null;
            Admin admin = admins.get(id);
            return admin == null ? new PaymentActor(DELETED, "ADMIN", at)
                    : new PaymentActor(admin.getFullName(), admin.getRole(), at);
        }
    }
}
