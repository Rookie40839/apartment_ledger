package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.entity.DocumentCategory;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.repository.DocumentCategoryRepository;
import com.apartmentledger.operations.repository.SocietyDocumentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentService {

    public static final long MAX_FILE_SIZE_BYTES = 5L * 1024 * 1024;
    public static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "application/pdf",
            "image/png",
            "image/jpeg",
            "image/webp"
    );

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

    public String getDownloadUrl(UUID societyId, UUID documentId) {
        SocietyDocument document = documentRepository.findByIdAndSocietyId(documentId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        return s3StorageService.generateDownloadPresignedUrl(document.getS3Key());
    }

    public String getResidentDownloadUrl(UUID societyId, UUID documentId) {
        SocietyDocument document = documentRepository.findByIdAndSocietyId(documentId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        if (!"ALL".equals(document.getVisibility()) && document.getVisibility() != null) {
            throw new ResourceNotFoundException("Document not found");
        }
        return s3StorageService.generateDownloadPresignedUrl(document.getS3Key());
    }

    public Map<String, String> getUploadUrl(UUID societyId, String fileName, String contentType, long sizeBytes) {
        validateUploadConstraints(contentType, sizeBytes);
        String key = generateS3Key(societyId, fileName);
        String url = s3StorageService.generateUploadPresignedUrl(key, contentType);
        return Map.of("url", url, "s3Key", key);
    }

    @Auditable(module = "DOCUMENTS", action = "UPLOAD_DOCUMENT")
    @Transactional
    public SocietyDocument saveDocumentMetadata(SocietyDocument document, UUID adminId) {
        if (getCategories(document.getSocietyId()).stream().noneMatch(c -> c.getId().equals(document.getCategoryId()))) {
            throw new BadRequestException("Choose one of your society's document categories");
        }
        if (document.getMimeType() != null) {
            validateContentType(document.getMimeType());
        }
        if (document.getSizeBytes() != null) {
            validateSize(document.getSizeBytes());
        }
        String expectedPrefix = "societies/" + document.getSocietyId() + "/documents/";
        String currentKey = document.getS3Key();
        if (currentKey == null || !currentKey.startsWith(expectedPrefix) || currentKey.contains("..")) {
            document.setS3Key(generateS3Key(document.getSocietyId(), document.getFileName()));
        }
        document.setUploadedBy(adminId);
        return documentRepository.save(document);
    }

    @Auditable(module = "DOCUMENTS", action = "DELETE_DOCUMENT")
    @Transactional
    public void deleteDocument(UUID societyId, UUID documentId) {
        SocietyDocument document = documentRepository.findByIdAndSocietyId(documentId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        documentRepository.delete(document);
    }

    @Auditable(module = "DOCUMENTS", action = "PIN_DOCUMENT")
    @Transactional
    public SocietyDocument pinDocument(UUID societyId, UUID documentId, boolean pin) {
        SocietyDocument document = documentRepository.findByIdAndSocietyId(documentId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        document.setPinned(pin);
        return documentRepository.save(document);
    }

    @Auditable(module = "DOCUMENTS", action = "ARCHIVE_DOCUMENT")
    @Transactional
    public SocietyDocument archiveDocument(UUID societyId, UUID documentId, boolean archive) {
        SocietyDocument document = documentRepository.findByIdAndSocietyId(documentId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Document not found"));
        document.setArchived(archive);
        return documentRepository.save(document);
    }

    private void validateUploadConstraints(String contentType, long sizeBytes) {
        validateContentType(contentType);
        validateSize(sizeBytes);
    }

    private void validateContentType(String contentType) {
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Unsupported content type: " + contentType);
        }
    }

    private void validateSize(long sizeBytes) {
        if (sizeBytes <= 0 || sizeBytes > MAX_FILE_SIZE_BYTES) {
            throw new BadRequestException("File size must be between 1 byte and 5 MB");
        }
    }

    public static String generateS3Key(UUID societyId, String fileName) {
        String base = (fileName == null) ? "" : fileName.replace("\\", "/");
        int lastSlash = base.lastIndexOf('/');
        if (lastSlash >= 0) {
            base = base.substring(lastSlash + 1);
        }
        String sanitized = base.replaceAll("[^a-zA-Z0-9._-]", "_");
        if (sanitized.isBlank() || sanitized.equals(".") || sanitized.equals("..")) {
            sanitized = "file";
        }
        return "societies/" + societyId + "/documents/" + UUID.randomUUID() + "/" + sanitized;
    }
}
