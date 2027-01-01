package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.DiscussionReply;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DiscussionReplyRepository extends JpaRepository<DiscussionReply, UUID> {
    List<DiscussionReply> findByDiscussionIdAndIsRemovedFalseOrderByCreatedAtAsc(UUID discussionId);

    java.util.Optional<DiscussionReply> findByIdAndDiscussionId(UUID id, UUID discussionId);
}
