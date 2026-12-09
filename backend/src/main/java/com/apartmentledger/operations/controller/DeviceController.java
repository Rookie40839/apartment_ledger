package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.service.PushService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the signed-in user's phone register for push notifications. Any authenticated role. */
@RestController
@RequestMapping("/api/v1/devices")
@RequiredArgsConstructor
public class DeviceController {

    public record DeviceRequest(String token, String platform) {}

    private final PushService pushService;

    @PostMapping
    public ResponseEntity<Void> register(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                         @RequestBody DeviceRequest request) {
        pushService.registerDevice(principal.societyId(), principal.userId(), principal.userType(),
                request.token(), request.platform());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    public ResponseEntity<Void> unregister(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                           @RequestBody DeviceRequest request) {
        pushService.unregisterDevice(principal.userId(), request.token());
        return ResponseEntity.noContent().build();
    }
}
