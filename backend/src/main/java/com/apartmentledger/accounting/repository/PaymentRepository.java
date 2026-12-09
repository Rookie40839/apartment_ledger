package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    List<Payment> findBySocietyIdOrderByPaymentDateDesc(UUID societyId);
    List<Payment> findByFlatIdOrderByPaymentDateDesc(UUID flatId);
    List<Payment> findByBillIdOrderByPaymentDateDesc(UUID billId);
    Optional<Payment> findByRazorpayOrderId(String razorpayOrderId);
    Optional<Payment> findByRazorpayPaymentId(String razorpayPaymentId);
    boolean existsByFlatIdAndStatusAndCreatedAtAfter(UUID flatId, String status, java.time.ZonedDateTime after);
    boolean existsByBillIdAndAmountPaiseAndCreatedAtAfter(UUID billId, Long amountPaise, java.time.ZonedDateTime after);
}
