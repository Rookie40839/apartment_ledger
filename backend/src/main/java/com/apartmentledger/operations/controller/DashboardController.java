package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.dto.AdminDashboardResponse;
import com.apartmentledger.operations.dto.FlatLight;
import com.apartmentledger.operations.dto.ResidentDashboardResponse;
import com.apartmentledger.operations.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/dashboard", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/admin")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
    public ResponseEntity<AdminDashboardResponse> getAdminDashboard(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(dashboardService.getAdminDashboard(principal.societyId()));
    }

    /** Staff only: a resident must never see which neighbours have paid. */
    @GetMapping("/admin/flats")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN', 'ACCOUNTANT', 'AUDITOR')")
    public ResponseEntity<List<FlatLight>> getFlatLights(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(dashboardService.getFlatLights(principal.societyId()));
    }

    @GetMapping("/resident")
    @PreAuthorize("hasRole('RESIDENT')")
    public ResponseEntity<ResidentDashboardResponse> getResidentDashboard(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        UUID flatId = principal.flatId() != null ? principal.flatId() : UUID.fromString("00000000-0000-0000-0000-000000000000");
        return ResponseEntity.ok(dashboardService.getResidentDashboard(principal.societyId(), flatId, principal.userId()));
    }
}
