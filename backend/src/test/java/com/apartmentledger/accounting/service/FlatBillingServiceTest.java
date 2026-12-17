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
    final LocalDate now = BillingMonths.current();

    @BeforeEach
    void setUp() {
        service = new FlatBillingService(repository, flatRepository);
        when(flatRepository.findById(flatId)).thenReturn(Optional.of(flat(flatId, societyId)));
        when(flatRepository.findById(foreignFlatId)).thenReturn(Optional.of(flat(foreignFlatId, UUID.randomUUID())));
        when(repository.findBySocietyIdAndFlatIdOrderByEffectiveFrom(any(), any())).thenAnswer(i -> rows.stream()
                .filter(r -> r.getSocietyId().equals(i.getArgument(0)) && r.getFlatId().equals(i.getArgument(1)))
                .sorted(java.util.Comparator.comparing(FlatBillingConfig::getEffectiveFrom)).toList());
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

    private List<String> schedule() {
        return service.schedule(societyId, flatId).stream()
                .map(r -> java.time.temporal.ChronoUnit.MONTHS.between(now, r.effectiveFrom()) + ":" + r.customAmountPaise()).toList();
    }

    @Test
    void aFutureChangeKeepsTheCurrentAmountUntilThen() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, now));
        service.set(societyId, flatId, new FlatBillingRequest(350_000L, now.plusMonths(3)));

        assertEquals(List.of("0:300000", "3:350000"), schedule());
        assertEquals(300_000L, service.get(societyId, flatId).orElseThrow().customAmountPaise());

        service.set(societyId, flatId, new FlatBillingRequest(360_000L, now.plusMonths(3)));
        assertEquals(List.of("0:300000", "3:360000"), schedule(), "the same month is corrected, not added twice");
    }

    @Test
    void onlyAChangeThatHasNotStartedCanBeCancelled() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, now));
        service.set(societyId, flatId, new FlatBillingRequest(350_000L, now.plusMonths(1)));

        assertThrows(BadRequestException.class, () -> service.cancel(societyId, flatId, now));
        assertThrows(ResourceNotFoundException.class, () -> service.cancel(societyId, flatId, now.plusMonths(2)));
        service.cancel(societyId, flatId, now.plusMonths(1));
        assertEquals(List.of("0:300000"), schedule());
    }

    @Test
    void aMonthThatCanNoLongerBeBilledKeepsItsAmount() {
        assertThrows(BadRequestException.class,
                () -> service.set(societyId, flatId, new FlatBillingRequest(300_000L, now.minusMonths(3))));
        assertThrows(BadRequestException.class, () -> service.remove(societyId, flatId, now.minusMonths(3)));
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, now.minusMonths(2)));
        assertEquals(List.of("-2:300000"), schedule());
    }

    @Test
    void effectiveFromMustBeTheFirstOfAMonth() {
        assertThrows(BadRequestException.class,
                () -> service.set(societyId, flatId, new FlatBillingRequest(300_000L, now.plusDays(14))));
        assertTrue(rows.isEmpty());
    }

    @Test
    void amountMustBePositive() {
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(0L, now)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(-1L, now)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(null, now)));
        assertThrows(BadRequestException.class, () -> service.set(societyId, flatId, new FlatBillingRequest(1L, null)));
        assertTrue(rows.isEmpty());
    }

    @Test
    void removeEndsTheAmountAndKeepsTheHistory() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, now.minusMonths(1)));
        service.set(societyId, flatId, new FlatBillingRequest(350_000L, now.plusMonths(2)));

        service.remove(societyId, flatId, null);

        assertEquals(List.of("-1:300000", "0:null"), schedule());
        assertTrue(service.get(societyId, flatId).isEmpty());
    }

    @Test
    void removeFromALaterMonthKeepsTheAmountUntilThen() {
        service.set(societyId, flatId, new FlatBillingRequest(300_000L, now));
        service.remove(societyId, flatId, now.plusMonths(2));
        assertEquals(List.of("0:300000", "2:null"), schedule());
        assertEquals(300_000L, service.get(societyId, flatId).orElseThrow().customAmountPaise());
    }

    @Test
    void removeWithNothingSetIsFine() {
        service.remove(societyId, flatId, null);
        assertTrue(rows.isEmpty());
        verify(repository, never()).delete(any());
    }

    @Test
    void aFlatOfAnotherSocietyIsNotFoundForEveryOperation() {
        assertThrows(ResourceNotFoundException.class, () -> service.get(societyId, foreignFlatId));
        assertThrows(ResourceNotFoundException.class,
                () -> service.set(societyId, foreignFlatId, new FlatBillingRequest(300_000L, now)));
        assertThrows(ResourceNotFoundException.class, () -> service.remove(societyId, foreignFlatId, null));
        assertTrue(rows.isEmpty());
    }

    @Test
    void anUnknownFlatIsNotFound() {
        assertThrows(ResourceNotFoundException.class,
                () -> service.set(societyId, UUID.randomUUID(), new FlatBillingRequest(300_000L, now)));
    }
}
