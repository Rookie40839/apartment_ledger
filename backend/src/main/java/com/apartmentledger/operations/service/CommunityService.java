package com.apartmentledger.operations.service;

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

    // --- Notices ---

    public List<Notice> getActiveNotices(UUID societyId) {
        return noticeRepository.findBySocietyIdAndIsArchivedFalseOrderByCreatedAtDesc(societyId);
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
        return meetingRepository.findBySocietyIdOrderByScheduledAtDesc(societyId);
    }

    public List<MeetingRsvp> getMeetingRsvps(UUID societyId, UUID meetingId) {
        meetingRepository.findByIdAndSocietyId(meetingId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Meeting not found"));
        return meetingRsvpRepository.findByMeetingId(meetingId);
    }

    @Auditable(module = "COMMUNITY", action = "SCHEDULE_MEETING")
    @Transactional
    public Meeting scheduleMeeting(Meeting meeting, UUID adminId) {
        meeting.setScheduledBy(adminId);
        Meeting saved = meetingRepository.save(meeting);

        notificationService.notifyActiveResidents(
                meeting.getSocietyId(),
                "NEW_MEETING",
                "Meeting Scheduled: " + meeting.getTitle(),
                "Scheduled for: " + meeting.getScheduledAt(),
                "/community/meetings/" + saved.getId()
        );

        return saved;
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
        return discussionReplyRepository.findByDiscussionIdOrderByCreatedAtAsc(discussionId);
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
        Discussion discussion = discussionRepository.findByIdAndSocietyId(reply.getDiscussionId(), societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Discussion not found"));
        
        if (discussion.isClosed()) {
            throw new ConflictException("Discussion is closed");
        }

        reply.setAuthorId(authorId);
        reply.setAuthorType(authorType);
        
        // Update discussion updated_at
        discussionRepository.save(discussion);
        
        return discussionReplyRepository.save(reply);
    }

    @Auditable(module = "COMMUNITY", action = "PIN_DISCUSSION")
    @Transactional
    public void togglePinDiscussion(UUID societyId, UUID discussionId) {
        Discussion discussion = discussionRepository.findByIdAndSocietyId(discussionId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Discussion not found"));
        discussion.setPinned(!discussion.isPinned());
        discussionRepository.save(discussion);
    }

    @Auditable(module = "COMMUNITY", action = "CLOSE_DISCUSSION")
    @Transactional
    public void toggleCloseDiscussion(UUID societyId, UUID discussionId) {
        Discussion discussion = discussionRepository.findByIdAndSocietyId(discussionId, societyId)
                .orElseThrow(() -> new ResourceNotFoundException("Discussion not found"));
        discussion.setClosed(!discussion.isClosed());
        discussionRepository.save(discussion);
    }
}
