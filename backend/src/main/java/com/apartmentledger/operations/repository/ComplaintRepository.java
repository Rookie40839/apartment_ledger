package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Complaint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, UUID> {
    List<Complaint> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    long countBySocietyIdAndCreatedAtGreaterThanEqual(UUID societyId, java.time.OffsetDateTime from);
    boolean existsByCategoryId(UUID categoryId);
    List<Complaint> findByResidentIdOrderByCreatedAtDesc(UUID residentId);
}
