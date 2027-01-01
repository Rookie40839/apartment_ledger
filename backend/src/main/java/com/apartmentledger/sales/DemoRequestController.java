package com.apartmentledger.sales;

import com.apartmentledger.common.ratelimit.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The website's "Book a demo" form (public), and the platform team's list of what came in. */
@RestController
@RequestMapping(value = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class DemoRequestController {

    private final DemoRequestService service;
    private final DemoRequestMailer mailer;
    private final RateLimiter rateLimiter;

    @PostMapping("/demo-requests")
    public ResponseEntity<Void> create(@Valid @RequestBody DemoRequestForm form, HttpServletRequest http) {
        rateLimiter.check("rl:demo-request:ip:" + http.getRemoteAddr(), 5, Duration.ofHours(1));
        mailer.notifyTeam(service.save(form));
        return ResponseEntity.status(HttpStatus.CREATED).build();
    }

    @GetMapping("/platform/demo-requests")
    @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<List<DemoRequest>> latest() {
        return ResponseEntity.ok(service.latest());
    }
}
