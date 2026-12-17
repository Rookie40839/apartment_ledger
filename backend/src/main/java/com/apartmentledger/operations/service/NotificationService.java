package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.entity.Notification;
import com.apartmentledger.operations.repository.NotificationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final SesEmailService sesEmailService;
    private final PushService pushService;
    private final ResidentRepository residentRepository;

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
        pushAfterCommit(societyId, userId, title, body, link);

        if (email != null && !email.isEmpty()) {
            // Titles and bodies carry user text (complaint titles, comments): escape it for the email.
            String htmlBody = String.format("<html><body><h3>%s</h3><p>%s</p></body></html>",
                    HtmlUtils.htmlEscape(title), HtmlUtils.htmlEscape(body == null ? "" : body));
            emailAfterCommit(email, () -> sesEmailService.sendEmail(email, title, htmlBody));
        }
    }

    /**
     * An in-app notification with a plain-text [body], and an email with its own HTML and an
     * optional attachment. HTML never goes into the in-app body: the apps show it as text.
     */
    @Transactional
    public void sendNotification(UUID societyId, UUID userId, String userType, String type, String title, String body,
                                 String link, String email, String emailHtml, EmailAttachment attachment) {
        notificationRepository.save(Notification.builder()
                .societyId(societyId)
                .userId(userId)
                .userType(userType)
                .type(type)
                .title(title)
                .body(body)
                .link(link)
                .isRead(false)
                .build());
        pushAfterCommit(societyId, userId, title, body, link);

        if (email != null && !email.isEmpty()) {
            emailAfterCommit(email, () -> sesEmailService.sendEmailWithAttachment(email, title, emailHtml, attachment));
        }
    }

    /**
     * Society-wide announcement (notice, meeting, poll): one notification per ACTIVE resident.
     * Inactive (moved-out or deleted) residents are not told. Returns the number notified.
     */
    @Transactional
    public int notifyActiveResidents(UUID societyId, String type, String title, String body, String link) {
        List<Resident> residents = residentRepository.findBySocietyIdAndStatus(societyId, "ACTIVE");
        for (Resident resident : residents) {
            sendNotification(societyId, resident.getId(), "RESIDENT", type, title, body, link, null);
        }
        return residents.size();
    }

    /** Push only once the notification row is committed, so a rollback never sends a phantom alert. */
    private void pushAfterCommit(UUID societyId, UUID userId, String title, String body, String link) {
        afterCommit(() -> pushService.sendToUser(societyId, userId, title, body, link));
    }

    /** The same for email. A failed email is logged and never undoes what it is about. */
    private void emailAfterCommit(String email, Runnable send) {
        afterCommit(() -> {
            try {
                send.run();
            } catch (Exception e) {
                log.error("Failed to send email to {}", email, e);
            }
        });
    }

    private static void afterCommit(Runnable task) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    public List<Notification> getUnreadNotifications(UUID userId) {
        return notificationRepository.findByUserIdAndIsReadFalseOrderByCreatedAtDesc(userId);
    }

    public Map<String, Object> getNotifications(UUID societyId, UUID userId, int page, int size) {
        Page<Notification> paged = notificationRepository
                .findBySocietyIdAndUserIdOrderByCreatedAtDesc(societyId, userId, PageRequest.of(page, size));
        long unreadCount = notificationRepository.countBySocietyIdAndUserIdAndIsReadFalse(societyId, userId);
        return Map.of(
                "content", paged.getContent(),
                "page", paged.getNumber(),
                "size", paged.getSize(),
                "totalElements", paged.getTotalElements(),
                "totalPages", paged.getTotalPages(),
                "unreadCount", unreadCount
        );
    }

    @Transactional
    public void markAsRead(UUID societyId, UUID userId, UUID notificationId) {
        Notification notification = notificationRepository.findByIdAndSocietyIdAndUserId(notificationId, societyId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Notification not found"));
        notification.setRead(true);
        notificationRepository.save(notification);
    }

    @Transactional
    public int markAllAsRead(UUID societyId, UUID userId) {
        return notificationRepository.markAllAsRead(societyId, userId);
    }
}
