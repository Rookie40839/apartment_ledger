package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.ElectionPosition;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ElectionPositionRepository extends JpaRepository<ElectionPosition, UUID> {
    List<ElectionPosition> findByElectionId(UUID electionId);
}
