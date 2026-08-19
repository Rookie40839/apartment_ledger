package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.PollOption;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface PollOptionRepository extends JpaRepository<PollOption, UUID> {
    List<PollOption> findByPollId(UUID pollId);
}
