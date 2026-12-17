package com.apartmentledger.operations.service;

import com.apartmentledger.config.rls.SystemScope;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.operations.entity.DeviceToken;
import com.apartmentledger.operations.push.PushSender;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class PushService {

    static final int MAX_TOKEN_LENGTH = 512;

    private final DeviceTokenRepository deviceTokenRepository;
    private final PushSender pushSender;

    /**
     * Records that this device belongs to the caller. A token already held by someone else (a phone
     * that changed hands, possibly across societies) is moved to the caller. The identity comes from
     * the authenticated principal, never from the request, so the system scope only widens the lookup.
     */
    @SystemScope
    public void registerDevice(UUID societyId, UUID userId, String userType, String token, String platform) {
        String cleaned = validate(token);
        String os = (platform == null || platform.isBlank()) ? "ANDROID" : platform.trim().toUpperCase();
        DeviceToken device = deviceTokenRepository.findByToken(cleaned).orElseGet(DeviceToken::new);
        device.setSocietyId(societyId);
        device.setUserId(userId);
        device.setUserType(userType);
        device.setToken(cleaned);
        device.setPlatform(os);
        try {
            // Not inside one transaction on purpose: a lost insert race must not poison this call.
            deviceTokenRepository.saveAndFlush(device);
        } catch (DataIntegrityViolationException e) {
            // A concurrent registration of the same token won the insert; the device is registered.
            log.debug("Device token registered concurrently");
        }
    }

    @Transactional
    public void unregisterDevice(UUID userId, String token) {
        if (token != null && !token.isBlank()) {
            deviceTokenRepository.deleteByTokenAndUserId(token.trim(), userId);
        }
    }

    /**
     * Pushes a notification to every device of one user. Best effort: runs off the request thread
     * and never throws, so a push outage cannot break the action that triggered it.
     */
    @Async
    public void sendToUser(UUID societyId, UUID userId, String title, String body, String link) {
        try {
            TenantContext.setTenantId(societyId);
            List<DeviceToken> devices = deviceTokenRepository.findByUserId(userId);
            for (DeviceToken device : devices) {
                try {
                    if (pushSender.send(device.getToken(), title, body, link) == PushSender.Result.INVALID_TOKEN) {
                        deviceTokenRepository.deleteByToken(device.getToken());
                    }
                } catch (RuntimeException e) {
                    log.warn("Push to one device failed: {}", e.toString());
                }
            }
        } catch (RuntimeException e) {
            log.warn("Push delivery failed: {}", e.toString());
        } finally {
            TenantContext.clear();
        }
    }

    private static String validate(String token) {
        if (token == null || token.isBlank()) {
            throw new com.apartmentledger.common.exception.BadRequestException("Device token is required");
        }
        String cleaned = token.trim();
        if (cleaned.length() > MAX_TOKEN_LENGTH) {
            throw new com.apartmentledger.common.exception.BadRequestException("Device token is too long");
        }
        return cleaned;
    }
}
