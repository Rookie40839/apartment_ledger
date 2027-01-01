package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Admin;
import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.AdminRepository;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.AppTime;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.entity.*;
import com.apartmentledger.operations.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class CommunityService {

    private final NoticeRepository noticeRepository;
    private final MeetingRepository meetingRepository;
    private final MeetingRsvpRepository meetingRsvpRepository;
    private final DiscussionRepository discussionRepository;
    private final DiscussionReplyRepository discussionReplyRepository;
    private final NoticeAcknowledgementRepository noticeAcknowledgementRepository;
    private final NotificationService notificationService;
    private final S3StorageService s3StorageService;
    private final NotificationDispatchLog dispatchLog;
    private final AdminRepository adminRepository;
    private final ResidentRepository residentRepository;

    /** MT-003: minutes are one PDF of at most 10 MB. */
    public static final long MAX_MINUTES_BYTES = 10L * 1024 * 1024;

    // --- Notices ---

    /** NB-003: expired notices are hidden at once, and archived by the nightly job. */
    public List<Notice> getActiveNotices(UUID societyId) {
        return noticeRepository.findVisible(societyId, com.apartmentledger.common.AppTime.today());
    }

    /** Archives this society's notices whose expiry date has passed. Returns how many. */
    @Transactional
    public int archiveExpiredNotices(UUID societyId) {
        return noticeRepository.archiveExpired(societyId, com.apartmentledger.common.AppTime.today());
    }

    @Auditable(module = "COMMUNITY", action = "CREATE_NOTICE")
    @Transactional
    public Notice createNotice(Notice notice, UUID adminId) {
        notice.setPostedBy(adminId);
        notice.setArchived(false);
        Notice saved = noticeRepository.save(notice);

        notificationService.notifyActiveResidents(
                notice.getSocietyId(),
                "NEW_NOTICE",
                "New Notice: " + notice.getTitle(),
                notice.getBody(),
                "/community/notices/" + saved.getId()
        );

        return saved;
    }

    @Auditable(module = "COMMUNITY", action = "ARCHIVE_NOTICE")
    @Transactional
    public void archiveNotice(UUID societyId, UUID noticeId) {
        Notice notice = noticeRepository.findByIdAndSocietyId(noticeId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Notice not found"));
        notice.setArchived(true);
        noticeRepository.save(notice);
    }

    @Transactional
    public long acknowledgeNotice(UUID societyId, UUID userId, UUID noticeId) {
        noticeRepository.findByIdAndSocietyId(noticeId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Notice not found"));
        if (!noticeAcknowledgementRepository.existsByNoticeIdAndUserId(noticeId, userId)) {
            noticeAcknowledgementRepository.save(NoticeAcknowledgement.builder()
                    .noticeId(noticeId)
                    .societyId(societyId)
                    .userId(userId)
                    .build());
        }
        return noticeAcknowledgementRepository.countByNoticeId(noticeId);
    }

    public long getNoticeAcknowledgementCount(UUID societyId, UUID noticeId) {
        noticeRepository.findByIdAndSocietyId(noticeId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Notice not found"));
        return noticeAcknowledgementRepository.countByNoticeId(noticeId);
    }

    public java.util.Map<String, Object> getMeetingRsvpSummary(UUID societyId, UUID meetingId) {
        meetingRepository.findByIdAndSocietyId(meetingId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting not found"));
        List<MeetingRsvp> rsvps = meetingRsvpRepository.findByMeetingId(meetingId);
        long attending = rsvps.stream().filter(r -> "ATTENDING".equals(r.getResponse())).count();
        long notAttending = rsvps.stream().filter(r -> "NOT_ATTENDING".equals(r.getResponse())).count();
        long maybe = rsvps.stream().filter(r -> "MAYBE".equals(r.getResponse())).count();
        return java.util.Map.of(
                "meetingId", meetingId,
                "attending", attending,
                "notAttending", notAttending,
                "maybe", maybe,
                "total", rsvps.size()
        );
    }

    // --- Meetings ---

    public List<Meeting> getMeetings(UUID societyId) {
        return getMeetings(societyId, null);
    }

    /** The meetings, each with this resident's own reply, so it still shows after a reload. */
    public List<Meeting> getMeetingsForResident(UUID societyId, String q, UUID residentId) {
        List<Meeting> meetings = getMeetings(societyId, q);
        Map<UUID, String> replies = meetingRsvpRepository
                .findByResidentIdAndMeetingIdIn(residentId, meetings.stream().map(Meeting::getId).toList()).stream()
                .collect(java.util.stream.Collectors.toMap(MeetingRsvp::getMeetingId, MeetingRsvp::getResponse));
        meetings.forEach(m -> m.setMyRsvp(replies.get(m.getId())));
        return meetings;
    }

    /** MT-004: newest first, optionally only those whose title or agenda contains q (any case). */
    public List<Meeting> getMeetings(UUID societyId, String q) {
        List<Meeting> meetings = meetingRepository.findBySocietyIdOrderByScheduledAtDesc(societyId);
        if (q == null || q.isBlank()) {
            return meetings;
        }
        String needle = q.trim().toLowerCase(java.util.Locale.ROOT);
        return meetings.stream()
                .filter(m -> contains(m.getTitle(), needle) || contains(m.getAgenda(), needle))
                .toList();
    }

    private static boolean contains(String text, String needle) {
        return text != null && text.toLowerCase(java.util.Locale.ROOT).contains(needle);
    }

    private Meeting meetingOfSociety(UUID societyId, UUID meetingId) {
        return meetingRepository.findByIdAndSocietyId(meetingId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting not found"));
    }

    private static String minutesPrefix(UUID societyId, UUID meetingId) {
        return "societies/" + societyId + "/meetings/" + meetingId + "/minutes/";
    }

    /** MT-003: a presigned PUT for the minutes PDF. Save the returned s3Key with saveMinutes. */
    public Map<String, String> minutesUploadUrl(UUID societyId, UUID meetingId, String contentType, long sizeBytes) {
        meetingOfSociety(societyId, meetingId);
        if (!"application/pdf".equalsIgnoreCase(contentType == null ? "" : contentType.trim())) {
            throw new com.apartmentledger.common.exception.BadRequestException("Minutes must be a PDF");
        }
        if (sizeBytes <= 0 || sizeBytes > MAX_MINUTES_BYTES) {
            throw new com.apartmentledger.common.exception.BadRequestException("The PDF must be between 1 byte and 10 MB");
        }
        String key = minutesPrefix(societyId, meetingId) + UUID.randomUUID() + ".pdf";
        return Map.of("url", s3StorageService.generateUploadPresignedUrl(key, "application/pdf"), "s3Key", key);
    }

    @Auditable(module = "COMMUNITY", action = "SAVE_MEETING_MINUTES")
    @Transactional
    public Meeting saveMinutes(UUID societyId, UUID meetingId, String s3Key) {
        Meeting meeting = meetingOfSociety(societyId, meetingId);
        if (s3Key == null || !s3Key.startsWith(minutesPrefix(societyId, meetingId)) || s3Key.contains("..")
                || !s3Key.endsWith(".pdf")) {
            throw new com.apartmentledger.common.exception.BadRequestException(
                    "Invalid minutes key: use the one minutes-upload-url returned for this meeting");
        }
        meeting.setMinutesS3Key(s3Key);
        return meetingRepository.save(meeting);
    }

    /** MT-004: any member of the society can read the minutes. */
    public Map<String, String> minutesUrl(UUID societyId, UUID meetingId) {
        Meeting meeting = meetingOfSociety(societyId, meetingId);
        if (!meeting.hasMinutes()) {
            throw new ResourceNotFoundException("This meeting has no minutes yet");
        }
        return Map.of("url", s3StorageService.generateDownloadPresignedUrl(meeting.getMinutesS3Key()));
    }

    public List<MeetingRsvp> getMeetingRsvps(UUID societyId, UUID meetingId) {
        meetingRepository.findByIdAndSocietyId(meetingId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting not found"));
        return meetingRsvpRepository.findByMeetingId(meetingId);
    }

    @Auditable(module = "COMMUNITY", action = "SCHEDULE_MEETING")
    @Transactional
    public Meeting scheduleMeeting(Meeting meeting, UUID adminId) {
        requireFuture(meeting.getScheduledAt());
        meeting.setScheduledBy(adminId);
        Meeting saved = meetingRepository.save(meeting);

        notificationService.notifyActiveResidents(
                meeting.getSocietyId(),
                "NEW_MEETING",
                "Meeting Scheduled: " + meeting.getTitle(),
                "Scheduled for: " + when(meeting),
                "/community/meetings/" + saved.getId()
        );

        return saved;
    }

    private static final java.time.format.DateTimeFormatter WHEN =
            java.time.format.DateTimeFormatter.ofPattern("EEE d MMM yyyy, h:mm a", java.util.Locale.ENGLISH);

    /** The meeting's time as people in India read it, never the raw UTC value. */
    private static String when(Meeting meeting) {
        return WHEN.format(meeting.getScheduledAt().atZoneSameInstant(com.apartmentledger.common.AppTime.ZONE));
    }

    private static void requireFuture(java.time.OffsetDateTime at) {
        if (!at.isAfter(com.apartmentledger.common.AppTime.now().toOffsetDateTime())) {
            throw new com.apartmentledger.common.exception.BadRequestException("Choose a date and time in the future");
        }
    }

    /** Changing or cancelling is only for a meeting that has not happened yet; a past one is the record. */
    private Meeting upcomingMeeting(UUID societyId, UUID meetingId) {
        Meeting meeting = meetingOfSociety(societyId, meetingId);
        if (!meeting.getScheduledAt().isAfter(com.apartmentledger.common.AppTime.now().toOffsetDateTime())) {
            throw new ConflictException("This meeting has already taken place");
        }
        return meeting;
    }

    @Auditable(module = "COMMUNITY", action = "UPDATE_MEETING")
    @Transactional
    public Meeting updateMeeting(UUID societyId, UUID meetingId, Meeting changes) {
        Meeting meeting = upcomingMeeting(societyId, meetingId);
        requireFuture(changes.getScheduledAt());
        boolean moved = !meeting.getScheduledAt().isEqual(changes.getScheduledAt());
        meeting.setTitle(changes.getTitle());
        meeting.setScheduledAt(changes.getScheduledAt());
        meeting.setVenue(changes.getVenue());
        meeting.setAgenda(changes.getAgenda());
        Meeting saved = meetingRepository.save(meeting);
        if (moved) {
            // A reply was for the old time. Someone who could not come then must still get the reminder.
            meetingRsvpRepository.deleteAll(meetingRsvpRepository.findByMeetingId(meetingId));
        }
        notificationService.notifyActiveResidents(societyId, "MEETING_UPDATED",
                (moved ? "Meeting moved: " : "Meeting updated: ") + saved.getTitle(),
                (moved ? "Now on " + when(saved) + ". Please reply again." : when(saved)
                        + (saved.getVenue() == null || saved.getVenue().isBlank() ? "" : ", at " + saved.getVenue())),
                "/community/meetings/" + saved.getId());
        return saved;
    }

    @Auditable(module = "COMMUNITY", action = "CANCEL_MEETING")
    @Transactional
    public void cancelMeeting(UUID societyId, UUID meetingId) {
        Meeting meeting = upcomingMeeting(societyId, meetingId);
        meetingRepository.delete(meeting); // its replies go with it (ON DELETE CASCADE)
        notificationService.notifyActiveResidents(societyId, "MEETING_CANCELLED",
                "Meeting cancelled: " + meeting.getTitle(),
                "It was planned for " + when(meeting) + ".", "/community/meetings");
    }

    @Transactional
    public void rsvpMeeting(UUID societyId, UUID meetingId, UUID residentId, String response) {
        meetingRepository.findByIdAndSocietyId(meetingId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting not found"));
        if (!java.util.Set.of("ATTENDING", "NOT_ATTENDING", "MAYBE").contains(response)) {
            throw new com.apartmentledger.common.exception.BadRequestException("Response must be ATTENDING, NOT_ATTENDING or MAYBE");
        }
        MeetingRsvp rsvp = meetingRsvpRepository.findByMeetingIdAndResidentId(meetingId, residentId)
                .orElse(MeetingRsvp.builder().meetingId(meetingId).residentId(residentId).build());
        
        rsvp.setResponse(response);
        meetingRsvpRepository.save(rsvp);
    }

    // --- Discussions ---

    /** DP-005: an admin removes a discussion (soft: it stays for the record, hidden from lists). */
    @Auditable(module = "COMMUNITY", action = "REMOVE_DISCUSSION")
    @Transactional
    public void removeDiscussion(UUID societyId, UUID discussionId) {
        Discussion discussion = visibleDiscussion(societyId, discussionId);
        discussion.setRemoved(true);
        discussionRepository.save(discussion);
    }

    /** A removed discussion is gone for everyone: no replies, no pinning, no reopening. */
    private Discussion visibleDiscussion(UUID societyId, UUID discussionId) {
        return discussionRepository.findByIdAndSocietyId(discussionId, societyId)
                .filter(d -> !d.isRemoved())
                .orElseThrow(() -> new ResourceNotFoundException("Discussion not found"));
    }

    public List<Discussion> getDiscussions(UUID societyId) {
        return discussionRepository.findBySocietyIdAndIsRemovedFalseOrderByIsPinnedDescCreatedAtDesc(societyId);
    }

    /**
     * discussion_replies has no society_id, so row-level security cannot protect it: load the
     * discussion with the caller's society first. A removed discussion's replies are gone too.
     */
    public List<DiscussionReply> getDiscussionReplies(UUID societyId, UUID discussionId) {
        discussionRepository.findByIdAndSocietyId(discussionId, societyId)
                .filter(d -> !d.isRemoved())
                .orElseThrow(() -> new ResourceNotFoundException("Discussion not found"));
        return discussionReplyRepository.findByDiscussionIdAndIsRemovedFalseOrderByCreatedAtAsc(discussionId);
    }

    @Auditable(module = "COMMUNITY", action = "CREATE_DISCUSSION")
    @Transactional
    public Discussion createDiscussion(Discussion discussion, UUID authorId, String authorType) {
        discussion.setAuthorId(authorId);
        discussion.setAuthorType(authorType);
        discussion.setPinned(false);
        discussion.setClosed(false);
        discussion.setRemoved(false);
        return discussionRepository.save(discussion);
    }

    @Transactional
    public DiscussionReply replyToDiscussion(UUID societyId, DiscussionReply reply, UUID authorId, String authorType) {
        Discussion discussion = visibleDiscussion(societyId, reply.getDiscussionId());
        
        if (discussion.isClosed()) {
            throw new ConflictException("Discussion is closed");
        }

        reply.setAuthorId(authorId);
        reply.setAuthorType(authorType);
        
        // Update discussion updated_at
        discussionRepository.save(discussion);
        
        return discussionReplyRepository.save(reply);
    }

    /** An admin removes one reply (soft, like a discussion). */
    @Auditable(module = "COMMUNITY", action = "REMOVE_DISCUSSION_REPLY")
    @Transactional
    public void removeReply(UUID societyId, UUID discussionId, UUID replyId) {
        DiscussionReply reply = visibleReply(societyId, discussionId, replyId);
        reply.setRemoved(true);
        discussionReplyRepository.save(reply);
    }

    private DiscussionReply visibleReply(UUID societyId, UUID discussionId, UUID replyId) {
        visibleDiscussion(societyId, discussionId);
        return discussionReplyRepository.findByIdAndDiscussionId(replyId, discussionId)
                .filter(r -> !r.isRemoved())
                .orElseThrow(() -> new ResourceNotFoundException("Reply not found"));
    }

    private static final int REPORT_EXCERPT = 300;

    /**
     * Someone reports a discussion, or one reply in it when {@code replyId} is set, or the person who
     * wrote it. Every active admin is told who wrote what and why it was reported, and can then remove
     * it. The author is not told, and nobody is told who reported it: it is
     * kept out of the audit log because admins read that. One person's repeat report of the same post on one day is ignored.
     */
    @Transactional
    public void reportContent(UUID societyId, UUID reporterId, UUID discussionId, UUID replyId, String reason) {
        Discussion discussion = visibleDiscussion(societyId, discussionId);
        DiscussionReply reply = replyId == null ? null : visibleReply(societyId, discussionId, replyId);
        if (!dispatchLog.claim(societyId, "CONTENT_REPORT", reply == null ? discussionId : replyId, reporterId, AppTime.today())) {
            return;
        }
        String author = reply == null
                ? authorName(societyId, discussion.getAuthorId(), discussion.getAuthorType())
                : authorName(societyId, reply.getAuthorId(), reply.getAuthorType());
        String text = reply == null ? discussion.getBody() : reply.getBody();
        String excerpt = text.length() <= REPORT_EXCERPT ? text : text.substring(0, REPORT_EXCERPT) + "...";
        String body = (reply == null ? "Discussion" : "Reply") + " by " + author + " in \"" + discussion.getTitle()
                + "\": \"" + excerpt + "\". Reason: " + reason.trim();
        for (Admin admin : adminRepository.findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
                societyId, "ACTIVE", List.of("ADMIN", "SUPER_ADMIN"))) {
            notificationService.sendNotification(societyId, admin.getId(), "ADMIN", "CONTENT_REPORT",
                    "A post was reported", body, "/admin/community/discussions", admin.getEmail());
        }
    }

    private String authorName(UUID societyId, UUID authorId, String authorType) {
        return ("ADMIN".equals(authorType)
                ? adminRepository.findByIdAndSocietyId(authorId, societyId).map(Admin::getFullName)
                : residentRepository.findByIdAndSocietyId(authorId, societyId).map(Resident::getFullName))
                .orElse("a former member");
    }

    @Auditable(module = "COMMUNITY", action = "PIN_DISCUSSION")
    @Transactional
    public void togglePinDiscussion(UUID societyId, UUID discussionId) {
        Discussion discussion = visibleDiscussion(societyId, discussionId);
        discussion.setPinned(!discussion.isPinned());
        discussionRepository.save(discussion);
    }

    @Auditable(module = "COMMUNITY", action = "CLOSE_DISCUSSION")
    @Transactional
    public void toggleCloseDiscussion(UUID societyId, UUID discussionId) {
        Discussion discussion = visibleDiscussion(societyId, discussionId);
        discussion.setClosed(!discussion.isClosed());
        discussionRepository.save(discussion);
    }
}
