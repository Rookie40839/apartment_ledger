package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Poll;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PollRepository extends JpaRepository<Poll, UUID> {
    List<Poll> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    List<Poll> findBySocietyIdAndRemovedFalseOrderByCreatedAtDesc(UUID societyId);
    Optional<Poll> findByIdAndSocietyId(UUID id, UUID societyId);
}
