package com.apartmentledger.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Public endpoint for mobile/web clients to check whether they need to update.
 */
@RestController
@RequestMapping(value = "/api/v1/app", produces = MediaType.APPLICATION_JSON_VALUE)
public class AppVersionController {

    @Value("${app.version.min-supported}")
    private String minSupportedVersion;

    @Value("${app.version.latest}")
    private String latestVersion;

    @Value("${app.version.update-url}")
    private String updateUrl;

    @GetMapping("/version-check")
    public ResponseEntity<Map<String, String>> versionCheck() {
        return ResponseEntity.ok(Map.of(
                "minSupportedVersion", minSupportedVersion,
                "latestVersion", latestVersion,
                "updateUrl", updateUrl
        ));
    }
}
