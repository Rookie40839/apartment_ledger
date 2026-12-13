package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Flat;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FlatRepository extends JpaRepository<Flat, UUID> {

    List<Flat> findBySocietyId(UUID societyId);

    long countBySocietyId(UUID societyId);

    long countBySocietyIdAndStatus(UUID societyId, String status);

    List<Flat> findBySocietyIdAndStatus(UUID societyId, String status);

    boolean existsBySocietyIdAndFlatNumber(UUID societyId, String flatNumber);

    /** Row lock that serialises every change to one flat's credit (refunds, advance applied to bills). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Flat f where f.id = :id")
    Optional<Flat> findByIdForUpdate(@Param("id") UUID id);
}
