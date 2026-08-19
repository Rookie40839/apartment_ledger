package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.entity.DocumentCategory;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.service.DocumentService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/operations/documents")
@RequiredArgsConstructor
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
    public ResponseEntity<Map<String, String>> getDownloadUrl(@PathVariable UUID documentId) {
        String url = documentService.getDownloadUrl(documentId);
        return ResponseEntity.ok(Map.of("url", url));
    }

    @GetMapping("/upload-url")
    public ResponseEntity<Map<String, String>> getUploadUrl(@RequestParam String s3Key, @RequestParam String contentType) {
        String url = documentService.getUploadUrl(s3Key, contentType);
        return ResponseEntity.ok(Map.of("url", url));
    }

    @PostMapping
    public ResponseEntity<SocietyDocument> saveDocument(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                        @RequestBody SocietyDocument document) {
        document.setSocietyId(principal.societyId());
        SocietyDocument saved = documentService.saveDocumentMetadata(document, principal.userId());
        return ResponseEntity.ok(saved);
    }

    @DeleteMapping("/{documentId}")
    public ResponseEntity<Void> deleteDocument(@PathVariable UUID documentId) {
        documentService.deleteDocument(documentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{documentId}/pin")
    public ResponseEntity<SocietyDocument> pinDocument(@PathVariable UUID documentId, @RequestParam boolean pin) {
        return ResponseEntity.ok(documentService.pinDocument(documentId, pin));
    }

    @PostMapping("/{documentId}/archive")
    public ResponseEntity<SocietyDocument> archiveDocument(@PathVariable UUID documentId, @RequestParam boolean archive) {
        return ResponseEntity.ok(documentService.archiveDocument(documentId, archive));
    }
}
