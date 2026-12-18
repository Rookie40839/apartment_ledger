package com.apartmentledger.operations.service;

import com.apartmentledger.operations.email.EmailSender;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.operations.entity.Notification;
import com.apartmentledger.operations.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationBroadcastTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private EmailSender emailSender;
    @Mock private PushService pushService;
    @Mock private ResidentRepository residentRepository;
    @InjectMocks private NotificationService notificationService;

    @Test
    void broadcastReachesEveryActiveResidentAndNoInactiveOne() {
        UUID societyId = UUID.randomUUID();
        Resident a = resident(societyId, "ACTIVE");
        Resident b = resident(societyId, "ACTIVE");
        Resident gone = resident(societyId, "INACTIVE");
        List<Resident> all = List.of(a, b, gone);
        when(residentRepository.findBySocietyIdAndStatus(eq(societyId), any())).thenAnswer(i -> all.stream()
                .filter(r -> r.getStatus().equals(i.getArgument(1))).toList());

        int sent = notificationService.notifyActiveResidents(societyId, "NEW_NOTICE", "Water cut", "Tue 10-12", "/n/1");

        assertEquals(2, sent);
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(2)).save(saved.capture());
        assertEquals(List.of(a.getId(), b.getId()), saved.getAllValues().stream().map(Notification::getUserId).toList());
        assertTrue(saved.getAllValues().stream().allMatch(n -> n.getUserId() != null && "RESIDENT".equals(n.getUserType())));
        verify(pushService, never()).sendToUser(any(), eq(gone.getId()), any(), any(), any());
    }

    private static Resident resident(UUID societyId, String status) {
        Resident r = new Resident();
        r.setId(UUID.randomUUID());
        r.setSocietyId(societyId);
        r.setStatus(status);
        return r;
    }
}
