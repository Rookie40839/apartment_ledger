package com.apartmentledger.accounting.entity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.ZonedDateTime;
import java.util.UUID;

@Getter
@Setter
@Entity
@Table(name = "payment_orders")
public class PaymentOrder {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "razorpay_order_id", nullable = false, unique = true, length = 200)
    private String razorpayOrderId;

    @Column(name = "bill_id", nullable = false)
    private UUID billId;

    @Column(name = "society_id", nullable = false)
    private UUID societyId;

    @Column(name = "flat_id", nullable = false)
    private UUID flatId;

    @Column(name = "amount_paise", nullable = false)
    private Long amountPaise;

    @Column(name = "status", nullable = false, length = 20)
    private String status = "CREATED"; // CREATED, PAID, FAILED

    @Column(name = "created_at", nullable = false, updatable = false)
    private ZonedDateTime createdAt = ZonedDateTime.now();
}
