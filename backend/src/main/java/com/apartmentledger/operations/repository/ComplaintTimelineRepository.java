package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.ComplaintTimeline;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ComplaintTimelineRepository extends JpaRepository<ComplaintTimeline, UUID> {
    List<ComplaintTimeline> findByComplaintIdOrderByCreatedAtAsc(UUID complaintId);
}
