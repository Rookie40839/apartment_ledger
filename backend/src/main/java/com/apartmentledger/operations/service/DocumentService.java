package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.operations.entity.DocumentCategory;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.repository.DocumentCategoryRepository;
import com.apartmentledger.operations.repository.SocietyDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentService {

    private final SocietyDocumentRepository documentRepository;
    private final DocumentCategoryRepository categoryRepository;
    private final S3StorageService s3StorageService;

    public List<DocumentCategory> getCategories(UUID societyId) {
        return categoryRepository.findBySocietyId(societyId);
    }

    public List<DocumentCategory> getResidentCategories(UUID societyId) {
        return categoryRepository.findBySocietyId(societyId).stream()
                .filter(c -> "ALL".equals(c.getVisibility()) || c.getVisibility() == null)
                .toList();
    }

    public List<SocietyDocument> getDocuments(UUID societyId) {
        return documentRepository.findBySocietyIdAndIsArchivedFalseOrderByIsPinnedDescUploadedAtDesc(societyId);
    }

    public List<SocietyDocument> getResidentDocuments(UUID societyId) {
        return documentRepository.findBySocietyIdAndIsArchivedFalseOrderByIsPinnedDescUploadedAtDesc(societyId).stream()
                .filter(d -> "ALL".equals(d.getVisibility()) || d.getVisibility() == null)
                .toList();
    }

    public String getDownloadUrl(UUID documentId) {
        SocietyDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        return s3StorageService.generateDownloadPresignedUrl(document.getS3Key());
    }

    public String getUploadUrl(String s3Key, String contentType) {
        return s3StorageService.generateUploadPresignedUrl(s3Key, contentType);
    }

    @Auditable(module = "DOCUMENTS", action = "UPLOAD_DOCUMENT")
    @Transactional
    public SocietyDocument saveDocumentMetadata(SocietyDocument document, UUID adminId) {
        document.setUploadedBy(adminId);
        return documentRepository.save(document);
    }

    @Auditable(module = "DOCUMENTS", action = "DELETE_DOCUMENT")
    @Transactional
    public void deleteDocument(UUID documentId) {
        documentRepository.deleteById(documentId);
    }

    @Auditable(module = "DOCUMENTS", action = "PIN_DOCUMENT")
    @Transactional
    public SocietyDocument pinDocument(UUID documentId, boolean pin) {
        SocietyDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        document.setPinned(pin);
        return documentRepository.save(document);
    }

    @Auditable(module = "DOCUMENTS", action = "ARCHIVE_DOCUMENT")
    @Transactional
    public SocietyDocument archiveDocument(UUID documentId, boolean archive) {
        SocietyDocument document = documentRepository.findById(documentId)
                .orElseThrow(() -> new IllegalArgumentException("Document not found"));
        document.setArchived(archive);
        return documentRepository.save(document);
    }
}
