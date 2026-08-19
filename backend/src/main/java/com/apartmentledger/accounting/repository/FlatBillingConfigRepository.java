package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.FlatBillingConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface FlatBillingConfigRepository extends JpaRepository<FlatBillingConfig, UUID> {
    Optional<FlatBillingConfig> findBySocietyIdAndFlatId(UUID societyId, UUID flatId);
}
