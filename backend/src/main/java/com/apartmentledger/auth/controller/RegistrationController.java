package com.apartmentledger.auth.controller;

import com.apartmentledger.auth.dto.*;
import com.apartmentledger.auth.service.RegistrationService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping(produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class RegistrationController {

    private final RegistrationService registrationService;

    @PostMapping("/api/v1/societies/register")
    public ResponseEntity<SocietyRegisterResponse> registerSociety(
            @Valid @RequestBody SocietyRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(registrationService.registerSociety(request));
    }

    @PostMapping("/api/v1/admin/register")
    public ResponseEntity<AdminRegisterResponse> registerAdmin(
            @Valid @RequestBody AdminRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(registrationService.registerAdmin(request));
    }

    @PostMapping("/api/v1/residents/register")
    public ResponseEntity<ResidentRegisterResponse> registerResident(
            @Valid @RequestBody ResidentRegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(registrationService.registerResident(request));
    }
}
