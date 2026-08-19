package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.SocietyDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface SocietyDocumentRepository extends JpaRepository<SocietyDocument, UUID> {
    List<SocietyDocument> findBySocietyIdAndIsArchivedFalseOrderByIsPinnedDescUploadedAtDesc(UUID societyId);
}
