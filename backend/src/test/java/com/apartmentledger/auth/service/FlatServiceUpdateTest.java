package com.apartmentledger.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.auth.dto.UpdateFlatRequest;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.auth.repository.RefreshTokenRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class FlatServiceUpdateTest {

    @Mock private FlatRepository flatRepository;
    @Mock private ResidentRepository residentRepository;
    @Mock private RefreshTokenRepository refreshTokenRepository;
    @Mock private DeviceTokenRepository deviceTokenRepository;
    @InjectMocks private FlatService flatService;

    private final UpdateFlatRequest request = new UpdateFlatRequest("B", 2, "VACANT");

    @Test
    void anotherSocietysFlatIs404LikeAMissingOne() {
        UUID mySociety = UUID.randomUUID();
        Flat foreign = Flat.builder().id(UUID.randomUUID()).societyId(UUID.randomUUID())
                .flatNumber("101").block("A").floor(1).status("OCCUPIED").build();
        when(flatRepository.findById(foreign.getId())).thenReturn(Optional.of(foreign));

        ResourceNotFoundException foreignEx = assertThrows(ResourceNotFoundException.class,
                () -> flatService.updateFlat(mySociety, foreign.getId(), request));
        UUID missing = UUID.randomUUID();
        when(flatRepository.findById(missing)).thenReturn(Optional.empty());
        ResourceNotFoundException missingEx = assertThrows(ResourceNotFoundException.class,
                () -> flatService.updateFlat(mySociety, missing, request));

        assertEquals(missingEx.getMessage(), foreignEx.getMessage(), "must not reveal that the id exists");
        verify(flatRepository, never()).save(any());
    }
}
