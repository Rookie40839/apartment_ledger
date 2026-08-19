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
@RequestMapping("/api/resident/documents")
@RequiredArgsConstructor
public class ResidentDocumentController {

    private final DocumentService documentService;

    @GetMapping("/categories")
    public ResponseEntity<List<DocumentCategory>> getCategories(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(documentService.getResidentCategories(principal.societyId()));
    }

    @GetMapping
    public ResponseEntity<List<SocietyDocument>> getDocuments(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(documentService.getResidentDocuments(principal.societyId()));
    }

    @GetMapping("/{documentId}/download")
    public ResponseEntity<Map<String, String>> getDownloadUrl(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                              @PathVariable UUID documentId) {
        // Validation could be added to ensure the resident has access
        String url = documentService.getDownloadUrl(documentId);
        return ResponseEntity.ok(Map.of("url", url));
    }
}
