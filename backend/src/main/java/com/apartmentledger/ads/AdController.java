package com.apartmentledger.ads;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** DS2: one house ad for a placement on a screen; 204 when there is none or the screen never shows ads. */
@RestController
@RequestMapping(value = "/api/v1/ads", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class AdController {

    private final AdService adService;

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<AdService.AdResponse> pick(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestParam String placement,
                                                     @RequestParam String screen) {
        return adService.pick(principal.societyId(), placement, screen)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }
}
