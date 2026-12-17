package com.apartmentledger.accounting.repository;

import com.apartmentledger.accounting.entity.FlatBillingConfig;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FlatBillingConfigRepository extends JpaRepository<FlatBillingConfig, UUID> {
    List<FlatBillingConfig> findBySocietyIdAndFlatIdOrderByEffectiveFrom(UUID societyId, UUID flatId);

    /** The row that applies to a bill for {@code month}, if the flat has any by then. */
    Optional<FlatBillingConfig> findFirstByFlatIdAndEffectiveFromLessThanEqualOrderByEffectiveFromDesc(UUID flatId, LocalDate month);
}
