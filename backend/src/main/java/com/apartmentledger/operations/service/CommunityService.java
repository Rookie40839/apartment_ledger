package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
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

        // Notify all residents (simple approach, send to everyone in society)
        // A real app might fetch all resident IDs and send bulk notifications
        notificationService.sendNotification(
                notice.getSocietyId(),
                null, // null could mean broadcast to society
                "RESIDENT",
                "NEW_NOTICE",
                "New Notice: " + notice.getTitle(),
                notice.getBody(),
                "/community/notices/" + saved.getId(),
                null
        );

        return saved;
    }

    @Auditable(module = "COMMUNITY", action = "ARCHIVE_NOTICE")
    @Transactional
    public void archiveNotice(UUID noticeId) {
        Notice notice = noticeRepository.findById(noticeId)
                .orElseThrow(() -> new IllegalArgumentException("Notice not found"));
        notice.setArchived(true);
        noticeRepository.save(notice);
    }

    // --- Meetings ---

    public List<Meeting> getMeetings(UUID societyId) {
        return meetingRepository.findBySocietyIdOrderByScheduledAtDesc(societyId);
    }

    public List<MeetingRsvp> getMeetingRsvps(UUID meetingId) {
        return meetingRsvpRepository.findByMeetingId(meetingId);
    }

    @Auditable(module = "COMMUNITY", action = "SCHEDULE_MEETING")
    @Transactional
    public Meeting scheduleMeeting(Meeting meeting, UUID adminId) {
        meeting.setScheduledBy(adminId);
        Meeting saved = meetingRepository.save(meeting);

        notificationService.sendNotification(
                meeting.getSocietyId(),
                null, 
                "RESIDENT",
                "NEW_MEETING",
                "Meeting Scheduled: " + meeting.getTitle(),
                "Scheduled for: " + meeting.getScheduledAt(),
                "/community/meetings/" + saved.getId(),
                null
        );

        return saved;
    }

    @Transactional
    public void rsvpMeeting(UUID meetingId, UUID residentId, String response) {
        MeetingRsvp rsvp = meetingRsvpRepository.findByMeetingIdAndResidentId(meetingId, residentId)
                .orElse(MeetingRsvp.builder().meetingId(meetingId).residentId(residentId).build());
        
        rsvp.setResponse(response);
        meetingRsvpRepository.save(rsvp);
    }

    // --- Discussions ---

    public List<Discussion> getDiscussions(UUID societyId) {
        return discussionRepository.findBySocietyIdAndIsRemovedFalseOrderByIsPinnedDescCreatedAtDesc(societyId);
    }

    public List<DiscussionReply> getDiscussionReplies(UUID discussionId) {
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
    public DiscussionReply replyToDiscussion(DiscussionReply reply, UUID authorId, String authorType) {
        Discussion discussion = discussionRepository.findById(reply.getDiscussionId())
                .orElseThrow(() -> new IllegalArgumentException("Discussion not found"));
        
        if (discussion.isClosed()) {
            throw new IllegalStateException("Discussion is closed");
        }

        reply.setAuthorId(authorId);
        reply.setAuthorType(authorType);
        
        // Update discussion updated_at
        discussionRepository.save(discussion);
        
        return discussionReplyRepository.save(reply);
    }

    @Auditable(module = "COMMUNITY", action = "PIN_DISCUSSION")
    @Transactional
    public void togglePinDiscussion(UUID discussionId) {
        Discussion discussion = discussionRepository.findById(discussionId)
                .orElseThrow(() -> new IllegalArgumentException("Discussion not found"));
        discussion.setPinned(!discussion.isPinned());
        discussionRepository.save(discussion);
    }

    @Auditable(module = "COMMUNITY", action = "CLOSE_DISCUSSION")
    @Transactional
    public void toggleCloseDiscussion(UUID discussionId) {
        Discussion discussion = discussionRepository.findById(discussionId)
                .orElseThrow(() -> new IllegalArgumentException("Discussion not found"));
        discussion.setClosed(!discussion.isClosed());
        discussionRepository.save(discussion);
    }
}
