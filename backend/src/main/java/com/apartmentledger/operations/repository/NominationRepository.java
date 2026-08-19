package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Nomination;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface NominationRepository extends JpaRepository<Nomination, UUID> {
    List<Nomination> findByElectionId(UUID electionId);
    List<Nomination> findByPositionId(UUID positionId);
}
