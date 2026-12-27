package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Notice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NoticeRepository extends JpaRepository<Notice, UUID> {
    List<Notice> findBySocietyIdAndIsArchivedFalseOrderByCreatedAtDesc(UUID societyId);
    List<Notice> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    Optional<Notice> findByIdAndSocietyId(UUID id, UUID societyId);

    /** NB-003: not archived, and not past its expiry date (the expiry day itself still shows). */
    @org.springframework.data.jpa.repository.Query("select n from Notice n where n.societyId = :societyId and n.isArchived = false "
            + "and (n.expiryDate is null or n.expiryDate >= :today) order by n.createdAt desc")
    List<Notice> findVisible(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                             @org.springframework.data.repository.query.Param("today") java.time.LocalDate today);

    /** Visible notices this person has not marked as seen. */
    @org.springframework.data.jpa.repository.Query("select count(n) from Notice n where n.societyId = :societyId and n.isArchived = false "
            + "and (n.expiryDate is null or n.expiryDate >= :today) "
            + "and not exists (select a.id from NoticeAcknowledgement a where a.noticeId = n.id and a.userId = :userId)")
    long countUnread(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                     @org.springframework.data.repository.query.Param("userId") UUID userId,
                     @org.springframework.data.repository.query.Param("today") java.time.LocalDate today);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Notice n set n.isArchived = true where n.societyId = :societyId "
            + "and n.isArchived = false and n.expiryDate < :today")
    int archiveExpired(@org.springframework.data.repository.query.Param("societyId") UUID societyId,
                       @org.springframework.data.repository.query.Param("today") java.time.LocalDate today);
}
