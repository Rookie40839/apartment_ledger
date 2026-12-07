package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;
import com.apartmentledger.operations.entity.DocumentCategory;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/operations/documents", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
public class DocumentController {

    private final DocumentService documentService;

    @GetMapping("/categories")
    public ResponseEntity<List<DocumentCategory>> getCategories(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(documentService.getCategories(principal.societyId()));
    }

    @GetMapping
    public ResponseEntity<List<SocietyDocument>> getDocuments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(documentService.getDocuments(principal.societyId()));
    }

    @GetMapping("/{documentId}/download")
    public ResponseEntity<Map<String, String>> getDownloadUrl(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID documentId) {
        String url = documentService.getDownloadUrl(principal.societyId(), documentId);
        return ResponseEntity.ok(Map.of("url", url));
    }

    @GetMapping("/upload-url")
    public ResponseEntity<Map<String, String>> getUploadUrl(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @RequestParam String fileName,
            @RequestParam String contentType,
            @RequestParam long sizeBytes) {
        return ResponseEntity.ok(documentService.getUploadUrl(principal.societyId(), fileName, contentType, sizeBytes));
    }

    @PostMapping
    public ResponseEntity<SocietyDocument> saveDocument(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                        @RequestBody SocietyDocument document) {
        SecurityUtils.validateSocietyAccess(principal, document.getSocietyId());
        document.setSocietyId(principal.societyId());
        SocietyDocument saved = documentService.saveDocumentMetadata(document, principal.userId());
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteDocument(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID documentId) {
        documentService.deleteDocument(principal.societyId(), documentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{documentId}/pin")
    public ResponseEntity<SocietyDocument> pinDocument(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID documentId,
            @RequestParam boolean pin) {
        return ResponseEntity.ok(documentService.pinDocument(principal.societyId(), documentId, pin));
    }

    @PostMapping("/{documentId}/archive")
    public ResponseEntity<SocietyDocument> archiveDocument(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID documentId,
            @RequestParam boolean archive) {
        return ResponseEntity.ok(documentService.archiveDocument(principal.societyId(), documentId, archive));
    }
}
