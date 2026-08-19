package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Poll;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PollRepository extends JpaRepository<Poll, UUID> {
    List<Poll> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
}
