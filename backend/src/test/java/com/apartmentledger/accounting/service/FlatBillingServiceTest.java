package com.apartmentledger.accounting.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.accounting.dto.FlatBillingRequest;
import com.apartmentledger.accounting.dto.FlatBillingResponse;
import com.apartmentledger.accounting.entity.FlatBillingConfig;
import com.apartmentledger.accounting.repository.FlatBillingConfigRepository;
import com.apartmentledger.auth.entity.Flat;
import com.apartmentledger.auth.repository.FlatRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FlatBillingServiceTest {

    @Mock FlatBillingConfigRepository repository;
    @Mock FlatRepository flatRepository;

    final List<FlatBillingConfig> rows = new ArrayList<>();
    FlatBillingService service;
    final UUID societyId = UUID.randomUUID();
    final UUID flatId = UUID.randomUUID();
    final UUID foreignFlatId = UUID.randomUUID();
    final LocalDate jan = LocalDate.of(2027, 1, 1);

    @BeforeEach
    void setUp() {
        service = new FlatBillingService(repository, flatRepository);
        when(flatRepository.findById(flatId)).thenReturn(Optional.of(flat(flatId, societyId)));
        when(flatRepository.findById(foreignFlatId)).thenReturn(Optional.of(flat(foreignFlatId, UUID.randomUUID())));
        when(repository.findBySocietyIdAndFlatId(any(), any())).thenAnswer(i -> rows.stream()
                .filter(r -> r.getSocietyId().equals(i.getArgument(0)) && r.getFlatId().equals(i.getArgument(1)))
                .findFirst());
        when(repository.save(any(FlatBillingConfig.class))).thenAnswer(i -> {
            FlatBillingConfig c = i.getArgument(0);
            if (!rows.contains(c)) rows.add(c);
            return c;
        });
        org.mockito.Mockito.doAnswer(i -> rows.remove(i.getArgument(0))).when(repository).delete(any(FlatBillingConfig.class));
    }

    private static Flat flat(UUID id, UUID society) {
        Flat f = new Flat();
        f.setId(id);
        f.setSocietyId(society);
        return f;
    }

    @Test
    void setCreatesThenReplacesOneRowPerFlat() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, jan));
        FlatBillingResponse updated = service.set(societyId, flatId, new FlatBillingRequest(350_000L, jan.plusMonths(2)));

        assertEquals(1, rows.size());
        assertEquals(350_000L, updated.customAmountPaise());
        assertEquals(jan.plusMonths(2), updated.effectiveFrom());
        assertEquals(350_000L, service.get(societyId, flatId).orElseThrow().customAmountPaise());
    }

    @Test
    void effectiveFromMustBeTheFirstOfAMonth() {
        assertThrows(BadRequestException.class,
                () -> service.set(societyId, flatId, new FlatBillingRequest(300_000L, jan.plusDays(14))));
        assertTrue(rows.isEmpty());
    }

    @Test
    void amountMustBePositive() {
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(0L, jan)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(-1L, jan)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(null, jan)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(1L, null)));
        assertTrue(rows.isEmpty());
    }

    @Test
    void removeGoesBackToTheDefault() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, jan));
        service.remove(societyId, flatId);
        assertTrue(rows.isEmpty());
        assertTrue(service.get(societyId, flatId).isEmpty());
    }

    @Test
    void removeWithNothingSetIsFine() {
        service.remove(societyId, flatId);
        verify(repository, never()).delete(any());
    }

    @Test
    void aFlatOfAnotherSocietyIsNotFoundForEveryOperation() {
        assertThrows(ResourceNotFoundException.class, () -> service.get(societyId, foreignFlatId));
        assertThrows(ResourceNotFoundException.class,
                () -> service.set(societyId, foreignFlatId, new FlatBillingRequest(300_000L, jan)));
        assertThrows(ResourceNotFoundException.class, () -> service.remove(societyId, foreignFlatId));
        assertTrue(rows.isEmpty());
    }

    @Test
    void anUnknownFlatIsNotFound() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.set(societyId, UUID.randomUUID(), new FlatBillingRequest(300_000L, jan)));
    }
}
