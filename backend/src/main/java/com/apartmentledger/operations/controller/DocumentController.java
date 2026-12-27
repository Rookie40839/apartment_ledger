package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;
import com.apartmentledger.operations.entity.DocumentCategory;
import com.apartmentledger.operations.entity.SocietyDocument;
import com.apartmentledger.operations.service.DocumentService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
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

    /** Not the entity: saving one that carries an existing id would overwrite that document. */
    public record DocumentRequest(UUID societyId, @NotNull UUID categoryId, @NotBlank @Size(max = 200) String title,
                                  String description, String s3Key, @NotBlank @Size(max = 200) String fileName,
                                  @NotBlank String mimeType, @NotNull Integer sizeBytes,
                                  @Pattern(regexp = "ALL|ADMIN_ONLY") String visibility) {}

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
                                                        @Valid @RequestBody DocumentRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.societyId());
        SocietyDocument document = SocietyDocument.builder().societyId(principal.societyId())
                .categoryId(request.categoryId()).title(request.title()).description(request.description())
                .s3Key(request.s3Key()).fileName(request.fileName()).mimeType(request.mimeType())
                .sizeBytes(request.sizeBytes()).visibility(request.visibility()).build();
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
