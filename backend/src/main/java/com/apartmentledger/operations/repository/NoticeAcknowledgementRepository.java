package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.NoticeAcknowledgement;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface NoticeAcknowledgementRepository extends JpaRepository<NoticeAcknowledgement, UUID> {
    boolean existsByNoticeIdAndUserId(UUID noticeId, UUID userId);
    long countByNoticeId(UUID noticeId);
}
