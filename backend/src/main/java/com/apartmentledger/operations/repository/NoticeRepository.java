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
}
