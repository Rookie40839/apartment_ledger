package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.PollVote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface PollVoteRepository extends JpaRepository<PollVote, UUID> {
    Optional<PollVote> findByPollIdAndResidentId(UUID pollId, UUID residentId);
    boolean existsByPollIdAndResidentId(UUID pollId, UUID residentId);
}
