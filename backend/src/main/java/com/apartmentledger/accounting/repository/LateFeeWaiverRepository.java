package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.LateFeeWaiver;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface LateFeeWaiverRepository extends JpaRepository<LateFeeWaiver, UUID> {
    List<LateFeeWaiver> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    List<LateFeeWaiver> findByBillId(UUID billId);
}
