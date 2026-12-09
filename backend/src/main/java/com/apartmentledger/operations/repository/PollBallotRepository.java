package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.PollBallot;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface PollBallotRepository extends JpaRepository<PollBallot, UUID> {
    boolean existsByPollIdAndFlatId(UUID pollId, UUID flatId);
    List<PollBallot> findByFlatIdAndPollIdIn(UUID flatId, Collection<UUID> pollIds);
    long countByPollId(UUID pollId);
}
