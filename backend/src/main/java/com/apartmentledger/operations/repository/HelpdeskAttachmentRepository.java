package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.HelpdeskAttachment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface HelpdeskAttachmentRepository extends JpaRepository<HelpdeskAttachment, UUID> {
    List<HelpdeskAttachment> findByComplaintId(UUID complaintId);
}
