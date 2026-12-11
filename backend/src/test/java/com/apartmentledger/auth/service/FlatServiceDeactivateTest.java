package com.apartmentledger.auth.service;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.operations.entity.DeviceToken;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FlatServiceDeactivateTest {

    @Mock private FlatRepository flatRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private DeviceTokenRepository deviceTokenRepository;
    @InjectMocks private FlatService flatService;

    private final UUID societyId = UUID.randomUUID();
    private final UUID flatId = UUID.randomUUID();

    private Resident resident() {
        Resident r = new Resident();
        r.setId(UUID.randomUUID());
        r.setSocietyId(societyId);
        r.setFlatId(flatId);
        r.setStatus("ACTIVE");
        when(residentRepository.findById(r.getId())).thenReturn(Optional.of(r));
        return r;
    }

    @Test
    void deactivatedResidentHasNoDeviceOrRefreshTokens() {
        Resident r = resident();
        // In-memory device tokens: one for this resident, one for a neighbour.
        UUID neighbour = UUID.randomUUID();
        List<DeviceToken> devices = new ArrayList<>(List.of(device(r.getId()), device(neighbour)));
        when(deviceTokenRepository.deleteAllByUserId(any())).thenAnswer(i -> {
            int before = devices.size();
            devices.removeIf(d -> d.getUserId().equals(i.getArgument(0)));
            return before - devices.size();
        });

        flatService.deactivateResident(societyId, flatId, r.getId());

        assertEquals("INACTIVE", r.getStatus());
        verify(residentRepository).save(r);
        verify(refreshTokenRepository).revokeAllByUserId(r.getId());
        assertTrue(devices.stream().noneMatch(d -> d.getUserId().equals(r.getId())));
        assertEquals(1, devices.size(), "other users' devices are untouched");
    }

    @Test
    void mismatchIsForbiddenNotUnauthorized() {
        Resident r = resident();

        assertThrows(ForbiddenException.class,
                () -> flatService.deactivateResident(societyId, UUID.randomUUID(), r.getId()));
        assertThrows(ForbiddenException.class,
                () -> flatService.deactivateResident(UUID.randomUUID(), flatId, r.getId()));

        assertEquals("ACTIVE", r.getStatus());
        verify(refreshTokenRepository, never()).revokeAllByUserId(any());
        verify(deviceTokenRepository, never()).deleteAllByUserId(any());
    }

    private static DeviceToken device(UUID userId) {
        DeviceToken d = new DeviceToken();
        d.setUserId(userId);
        d.setToken("tok-" + UUID.randomUUID());
        return d;
    }
}
