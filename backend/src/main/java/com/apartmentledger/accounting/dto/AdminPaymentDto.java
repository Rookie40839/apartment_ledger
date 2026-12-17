package com.apartmentledger.accounting.dto;

import com.apartmentledger.accounting.entity.Payment;
import com.apartmentledger.accounting.service.PaymentAuditTrail.Trail;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.UUID;

/**
 * A payment as the committee and auditors see it, with who entered it and who confirmed or rejected it.
 * An empty confirmedBy on a CONFIRMED payment means the reviewer was not recorded at the time.
 */
public record AdminPaymentDto(UUID id, UUID billId, UUID flatId, String aptCode, Long amountPaise, String paymentMethod,
                              LocalDate paymentDate, String referenceId, String status, String notes, UUID submissionId,
                              ZonedDateTime submittedAt, String reviewNote, ZonedDateTime createdAt,
                              PaymentActor enteredBy, PaymentActor confirmedBy, PaymentActor rejectedBy) {

    public static AdminPaymentDto of(Payment p, Trail trail) {
        return new AdminPaymentDto(p.getId(), p.getBillId(), p.getFlatId(), p.getAptCode(), p.getAmountPaise(),
                p.getPaymentMethod(), p.getPaymentDate(), p.getReferenceId(), p.getStatus(), p.getNotes(),
                p.getSubmissionId(), p.getSubmittedAt(), p.getReviewNote(), p.getCreatedAt(),
                trail.enteredBy(p), trail.confirmedBy(p), trail.rejectedBy(p));
    }
}
