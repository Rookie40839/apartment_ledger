package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Discussion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DiscussionRepository extends JpaRepository<Discussion, UUID> {
    List<Discussion> findBySocietyIdAndIsRemovedFalseOrderByIsPinnedDescCreatedAtDesc(UUID societyId);
    Optional<Discussion> findByIdAndSocietyId(UUID id, UUID societyId);
}
