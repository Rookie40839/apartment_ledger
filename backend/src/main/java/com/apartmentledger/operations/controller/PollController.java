package com.apartmentledger.operations.controller;

import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.dto.CreatePollRequest;
import com.apartmentledger.operations.dto.PollView;
import com.apartmentledger.operations.service.PollService;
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
@RequestMapping(value = "/api/v1/community", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class PollController {

    private final PollService pollService;
    private final ResidentRepository residentRepository;

    @GetMapping("/polls")
    public ResponseEntity<List<PollView>> list(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        UUID flatId = null;
        if ("RESIDENT".equals(principal.userType())) {
            flatId = residentRepository.findById(principal.userId())
                    .filter(r -> principal.societyId().equals(r.getSocietyId()))
                    .map(r -> r.getFlatId()).orElse(null);
        }
        return ResponseEntity.ok(pollService.list(principal.societyId(), flatId));
    }

    @PostMapping("/admin/polls")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<PollView> create(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @RequestBody CreatePollRequest request) {
        return ResponseEntity.ok(pollService.create(principal.societyId(), principal.userId(), request));
    }

    @DeleteMapping("/admin/polls/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> remove(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @PathVariable UUID id) {
        pollService.remove(principal.societyId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/polls/{id}/close")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> close(@AuthenticationPrincipal ApartmentLedgerPrincipal principal, @PathVariable UUID id) {
        pollService.close(principal.societyId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/resident/polls/{id}/vote")
    @PreAuthorize("hasRole('RESIDENT')")
    public ResponseEntity<Void> vote(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                     @PathVariable UUID id, @RequestBody Map<String, UUID> body) {
        UUID optionId = body.get("optionId");
        if (optionId == null) {
            throw new com.apartmentledger.common.exception.BadRequestException("Choose an option");
        }
        pollService.vote(principal.societyId(), principal.userId(), id, optionId);
        return ResponseEntity.noContent().build();
    }
}
