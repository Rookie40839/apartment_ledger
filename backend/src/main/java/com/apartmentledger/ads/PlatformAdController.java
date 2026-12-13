package com.apartmentledger.ads;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** DS2: platform admins manage house ads, for one society or for all. */
@RestController
@RequestMapping(value = "/api/v1/platform/ads", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasRole('PLATFORM_ADMIN')")
public class PlatformAdController {

    private final AdService adService;

    @GetMapping
    public ResponseEntity<List<Ad>> all() {
        return ResponseEntity.ok(adService.all());
    }

    @PostMapping
    public ResponseEntity<Ad> create(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                     @RequestBody AdService.AdRequest request) {
        return ResponseEntity.ok(adService.create(request, principal.userId()));
    }

    @PutMapping("/{id}")
    public ResponseEntity<Ad> update(@PathVariable UUID id, @RequestBody AdService.AdRequest request) {
        return ResponseEntity.ok(adService.update(id, request));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        adService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/image-upload-url")
    public ResponseEntity<Map<String, String>> imageUploadUrl(@RequestBody AdService.ImageUploadRequest request) {
        return ResponseEntity.ok(adService.imageUploadUrl(request));
    }
}
