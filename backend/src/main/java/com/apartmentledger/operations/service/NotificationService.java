package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.Emails;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.email.EmailCategory;
import com.apartmentledger.operations.email.EmailMessage;
import com.apartmentledger.operations.email.EmailSender;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final EmailSender emailSender;
    private final PushService pushService;
    private final ResidentRepository residentRepository;

    /**
     * L3: the same mail to many people, skipped first when the day's email budget runs low. Everything else
     * that goes through here is NORMAL; OTP, invite code and approval mail is CRITICAL and does not come here.
     */
    static final Set<String> BULK_TYPES = Set.of("BILL_DUE_REMINDER", "BILL_OVERDUE_REMINDER", "MEETING_REMINDER",
            "ADMIN_DIGEST", "BILL_GENERATED", "NEW_NOTICE", "NEW_POLL", "NEW_MEETING",
            "MEETING_UPDATED", "MEETING_CANCELLED");

    static EmailCategory categoryOf(String type) {
        return type != null && BULK_TYPES.contains(type) ? EmailCategory.BULK : EmailCategory.NORMAL;
    }

    private static EmailMessage email(String type, String to, String subject, String html) {
        return EmailMessage.of(categoryOf(type), type == null ? null : type.toLowerCase(Locale.ROOT), to, subject, html);
    }

    @Transactional
    public void sendNotification(UUID societyId, UUID userId, String userType, String type, String title, String body, String link, String email) {
        Notification notification = Notification.builder()
                .societyId(societyId)
                .userId(userId)
                .userType(userType)
                .type(type)
                .title(fit(title))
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
            emailAfterCommit(email, () -> emailSender.send(email(type, email, title, htmlBody)));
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
                .title(fit(title))
                .body(body)
                .link(link)
                .isRead(false)
                .build());
        pushAfterCommit(societyId, userId, title, body, link);

        if (email != null && !email.isEmpty()) {
            emailAfterCommit(email, () -> emailSender.send(email(type, email, title, emailHtml).withAttachment(attachment)));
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

    /** The column's length. A title that fits its notice can be too long with "New Notice: " in front. */
    private static final int MAX_TITLE = 200;

    static String fit(String title) {
        return title == null || title.length() <= MAX_TITLE ? title : title.substring(0, MAX_TITLE - 3) + "...";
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
                log.error("Failed to send email to {}", Emails.mask(email), e);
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
