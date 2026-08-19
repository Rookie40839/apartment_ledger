package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.DocumentCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface DocumentCategoryRepository extends JpaRepository<DocumentCategory, UUID> {
    List<DocumentCategory> findBySocietyId(UUID societyId);
}
