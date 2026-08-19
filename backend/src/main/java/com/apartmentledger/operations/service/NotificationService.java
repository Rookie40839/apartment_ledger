package com.apartmentledger.operations.service;

import com.apartmentledger.operations.entity.Notification;
import com.apartmentledger.operations.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final SesEmailService sesEmailService;

    @Transactional
    public void sendNotification(UUID societyId, UUID userId, String userType, String type, String title, String body, String link, String email) {
        Notification notification = Notification.builder()
                .societyId(societyId)
                .userId(userId)
                .userType(userType)
                .type(type)
                .title(title)
                .body(body)
                .link(link)
                .isRead(false)
                .build();

        notificationRepository.save(notification);

        if (email != null && !email.isEmpty()) {
            String htmlBody = String.format("<html><body><h3>%s</h3><p>%s</p></body></html>", title, body);
            try {
                sesEmailService.sendEmail(email, title, htmlBody);
            } catch (Exception e) {
                log.error("Failed to send email to {}", email, e);
            }
        }
    }

    public List<Notification> getUnreadNotifications(UUID userId) {
        return notificationRepository.findByUserIdAndIsReadFalseOrderByCreatedAtDesc(userId);
    }

    @Transactional
    public void markAsRead(UUID notificationId) {
        notificationRepository.findById(notificationId).ifPresent(notification -> {
            notification.setRead(true);
            notificationRepository.save(notification);
        });
    }
}
