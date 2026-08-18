package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Flat;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface FlatRepository extends JpaRepository<Flat, UUID> {

    List<Flat> findBySocietyId(UUID societyId);

    boolean existsBySocietyIdAndFlatNumber(UUID societyId, String flatNumber);
}
