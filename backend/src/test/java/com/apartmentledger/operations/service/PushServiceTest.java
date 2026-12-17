package com.apartmentledger.operations.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.config.rls.TenantContext;
import com.apartmentledger.operations.entity.DeviceToken;
import com.apartmentledger.operations.push.PushSender;
import com.apartmentledger.operations.repository.DeviceTokenRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PushServiceTest {

    @Mock DeviceTokenRepository repository;
    @Mock PushSender sender;
    @InjectMocks PushService service;

    UUID societyId = UUID.randomUUID();
    UUID userId = UUID.randomUUID();

    private DeviceToken device(String token) {
        DeviceToken d = new DeviceToken();
        d.setToken(token);
        d.setUserId(userId);
        d.setSocietyId(societyId);
        return d;
    }

    @Test
    void registeringAnUnknownTokenCreatesItForTheCaller() {
        when(repository.findByToken("tok")).thenReturn(Optional.empty());

        service.registerDevice(societyId, userId, "RESIDENT", "  tok  ", null);

        ArgumentCaptor<DeviceToken> saved = ArgumentCaptor.forClass(DeviceToken.class);
        verify(repository).saveAndFlush(saved.capture());
        assertEquals("tok", saved.getValue().getToken());
        assertEquals(userId, saved.getValue().getUserId());
        assertEquals("RESIDENT", saved.getValue().getUserType());
        assertEquals("ANDROID", saved.getValue().getPlatform());
    }

    @Test
    void aTokenHeldBySomeoneElseMovesToTheCaller() {
        DeviceToken old = device("tok");
        old.setUserId(UUID.randomUUID());
        old.setSocietyId(UUID.randomUUID());
        when(repository.findByToken("tok")).thenReturn(Optional.of(old));

        service.registerDevice(societyId, userId, "ADMIN", "tok", "android");

        verify(repository).saveAndFlush(old);
        assertEquals(userId, old.getUserId());
        assertEquals(societyId, old.getSocietyId());
        assertEquals("ADMIN", old.getUserType());
    }

    @Test
    void blankOrOversizedTokensAreRejected() {
        assertThrows(BadRequestException.class, () -> service.registerDevice(societyId, userId, "ADMIN", " ", null));
        assertThrows(BadRequestException.class,
                () -> service.registerDevice(societyId, userId, "ADMIN", "x".repeat(513), null));
        verify(repository, never()).saveAndFlush(any());
    }

    @Test
    void sendsToEveryDeviceOfTheUserUnderThatSocietysScope() {
        when(repository.findByUserId(userId)).thenAnswer(i -> {
            assertEquals(societyId, TenantContext.tenantId());
            return List.of(device("a"), device("b"));
        });
        when(sender.send(anyString(), anyString(), anyString(), anyString())).thenReturn(PushSender.Result.SENT);

        service.sendToUser(societyId, userId, "Title", "Body", "/resident/dues");

        verify(sender).send("a", "Title", "Body", "/resident/dues");
        verify(sender).send("b", "Title", "Body", "/resident/dues");
        assertNull(TenantContext.tenantId());
    }

    @Test
    void forgetsTokensTheProviderRejectsAndKeepsTheRest() {
        when(repository.findByUserId(userId)).thenReturn(List.of(device("dead"), device("ok")));
        when(sender.send("dead", "T", "B", null)).thenReturn(PushSender.Result.INVALID_TOKEN);
        when(sender.send("ok", "T", "B", null)).thenReturn(PushSender.Result.SENT);

        service.sendToUser(societyId, userId, "T", "B", null);

        verify(repository).deleteByToken("dead");
        verify(repository, never()).deleteByToken("ok");
    }

    @Test
    void oneFailingDeviceDoesNotStopTheOthersAndTransientFailuresKeepTheToken() {
        when(repository.findByUserId(userId)).thenReturn(List.of(device("a"), device("b"), device("c")));
        when(sender.send("a", "T", "B", null)).thenThrow(new RuntimeException("boom"));
        when(sender.send("b", "T", "B", null)).thenReturn(PushSender.Result.FAILED);
        when(sender.send("c", "T", "B", null)).thenReturn(PushSender.Result.SENT);

        service.sendToUser(societyId, userId, "T", "B", null);

        verify(sender).send("c", "T", "B", null);
        verify(repository, never()).deleteByToken(anyString());
    }

    @Test
    void aDatabaseFailureNeverEscapesAndStillClearsTheScope() {
        when(repository.findByUserId(userId)).thenThrow(new RuntimeException("db down"));

        service.sendToUser(societyId, userId, "T", "B", null);

        assertNull(TenantContext.tenantId());
    }
}
