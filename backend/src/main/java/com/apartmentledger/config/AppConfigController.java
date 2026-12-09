package com.apartmentledger.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Public switches the mobile app needs before anyone is signed in. */
@RestController
@RequestMapping(value = "/api/v1/app", produces = MediaType.APPLICATION_JSON_VALUE)
public class AppConfigController {

    @Value("${app.sms-verification.required:false}")
    private boolean smsVerificationRequired;

    @GetMapping("/config")
    public ResponseEntity<Map<String, Object>> config() {
        return ResponseEntity.ok(Map.of("smsVerificationRequired", smsVerificationRequired));
    }
}
