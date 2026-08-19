package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.BillingConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface BillingConfigRepository extends JpaRepository<BillingConfig, UUID> {
    Optional<BillingConfig> findBySocietyId(UUID societyId);
}
