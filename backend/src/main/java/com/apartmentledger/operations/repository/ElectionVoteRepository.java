package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.ElectionVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ElectionVoteRepository extends JpaRepository<ElectionVote, UUID> {
    boolean existsByPositionIdAndResidentId(UUID positionId, UUID residentId);
    Optional<ElectionVote> findByPositionIdAndResidentId(UUID positionId, UUID residentId);
}
