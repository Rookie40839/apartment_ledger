package com.apartmentledger.accounting.controller;

import com.apartmentledger.accounting.dto.FlatBillingChange;
import com.apartmentledger.accounting.dto.FlatBillingRequest;
import com.apartmentledger.accounting.dto.FlatBillingResponse;
import com.apartmentledger.accounting.service.FlatBillingService;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** A flat's own monthly maintenance amount. Same roles that may change the society's billing settings. */
@RestController
@RequestMapping(value = "/api/v1/admin/flats/{flatId}/billing", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT')")
public class FlatBillingController {

    private final FlatBillingService flatBillingService;

    /** 200 with the custom amount, or 204 when the flat uses the society default. */
    @GetMapping
    public ResponseEntity<FlatBillingResponse> get(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                   @PathVariable UUID flatId) {
        return flatBillingService.get(principal.societyId(), flatId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PutMapping
    public ResponseEntity<FlatBillingResponse> set(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                   @PathVariable UUID flatId,
                                                   @Valid @RequestBody FlatBillingRequest request) {
        return ResponseEntity.ok(flatBillingService.set(principal.societyId(), flatId, request));
    }

    /** Every change of the flat's amount, past and upcoming, oldest first. */
    @GetMapping("/schedule")
    public ResponseEntity<List<FlatBillingChange>> schedule(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                            @PathVariable UUID flatId) {
        return ResponseEntity.ok(flatBillingService.schedule(principal.societyId(), flatId));
    }

    /** Back to the society's amount from a month on; this month without {@code from}. */
    @DeleteMapping
    public ResponseEntity<Void> remove(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                       @PathVariable UUID flatId,
                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from) {
        flatBillingService.remove(principal.societyId(), flatId, from);
        return ResponseEntity.noContent().build();
    }

    /** Cancels one change that has not started yet. */
    @DeleteMapping("/schedule/{effectiveFrom}")
    public ResponseEntity<Void> cancel(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @PathVariable UUID flatId,
                                       @PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate effectiveFrom) {
        flatBillingService.cancel(principal.societyId(), flatId, effectiveFrom);
        return ResponseEntity.noContent().build();
    }
}
