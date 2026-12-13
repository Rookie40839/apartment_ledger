package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.ComplaintCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ComplaintCategoryRepository extends JpaRepository<ComplaintCategory, UUID> {
    List<ComplaintCategory> findBySocietyId(UUID societyId);
    List<ComplaintCategory> findBySocietyIdAndActiveTrue(UUID societyId);
    java.util.Optional<ComplaintCategory> findByIdAndSocietyId(UUID id, UUID societyId);
}
