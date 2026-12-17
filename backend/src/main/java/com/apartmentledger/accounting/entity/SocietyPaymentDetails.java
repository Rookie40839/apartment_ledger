package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import java.time.ZonedDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.Setter;

/** B2: the society's own UPI ID and bank account, shown to its residents. One row per society. */
@Getter
@Setter
@Entity
@Table(name = "society_payment_details")
public class SocietyPaymentDetails {

    @Id
    @Column(name = "society_id")
    private UUID societyId;

    @Column(name = "upi_vpa", length = 321)
    private String upiVpa;

    @Column(name = "payee_name", length = 100)
    private String payeeName;

    @Column(name = "bank_account_name", length = 100)
    private String bankAccountName;

    @Column(name = "bank_account_number", length = 18)
    private String bankAccountNumber;

    @Column(name = "ifsc", length = 11)
    private String ifsc;

    @Column(name = "bank_name", length = 100)
    private String bankName;

    @Column(name = "upi_qr_s3_key", length = 500)
    private String upiQrS3Key;

    @Column(name = "updated_by", nullable = false)
    private UUID updatedBy;

    @Column(name = "updated_at", nullable = false)
    private ZonedDateTime updatedAt;

    /** Residents can pay (and so submit a UTR) once there is a UPI ID or a complete bank account. */
    public boolean canReceivePayments() {
        return upiVpa != null || (bankAccountNumber != null && ifsc != null);
    }
}
