package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;
import com.apartmentledger.operations.entity.*;
import com.apartmentledger.operations.service.CommunityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/community", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityService communityService;

    // --- Notices ---

    @GetMapping("/notices")
    public ResponseEntity<List<Notice>> getNotices(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getActiveNotices(principal.societyId()));
    }

    @PostMapping("/admin/notices")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Notice> createNotice(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @RequestBody Notice notice) {
        SecurityUtils.validateSocietyAccess(principal, notice.getSocietyId());
        notice.setSocietyId(principal.societyId());
        return ResponseEntity.ok(communityService.createNotice(notice, principal.userId()));
    }

    @DeleteMapping("/admin/notices/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> archiveNotice(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                              @PathVariable UUID id) {
        communityService.archiveNotice(principal.societyId(), id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/notices/{id}/acknowledge")
    public ResponseEntity<Map<String, Object>> acknowledgeNotice(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID id) {
        long count = communityService.acknowledgeNotice(principal.societyId(), principal.userId(), id);
        return ResponseEntity.ok(Map.of("noticeId", id, "acknowledgementCount", count));
    }

    @GetMapping("/admin/notices/{id}/acknowledgements")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getNoticeAcknowledgements(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID id) {
        long count = communityService.getNoticeAcknowledgementCount(principal.societyId(), id);
        return ResponseEntity.ok(Map.of("noticeId", id, "acknowledgementCount", count));
    }

    // --- Meetings ---

    @GetMapping("/meetings")
    public ResponseEntity<List<Meeting>> getMeetings(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                     @RequestParam(required = false) String q) {
        return ResponseEntity.ok(communityService.getMeetings(principal.societyId(), q));
    }

    @GetMapping("/meetings/{id}/rsvps")
    public ResponseEntity<List<MeetingRsvp>> getMeetingRsvps(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                             @PathVariable UUID id) {
        return ResponseEntity.ok(communityService.getMeetingRsvps(principal.societyId(), id));
    }

    @GetMapping("/admin/meetings/{id}/rsvp-summary")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Map<String, Object>> getMeetingRsvpSummary(
            @AuthenticationPrincipal ApartmentLedgerPrincipal principal,
            @PathVariable UUID id) {
        return ResponseEntity.ok(communityService.getMeetingRsvpSummary(principal.societyId(), id));
    }

    @PostMapping("/admin/meetings")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Meeting> scheduleMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                   @RequestBody Meeting meeting) {
        SecurityUtils.validateSocietyAccess(principal, meeting.getSocietyId());
        meeting.setSocietyId(principal.societyId());
        return ResponseEntity.ok(communityService.scheduleMeeting(meeting, principal.userId()));
    }

    @PostMapping("/resident/meetings/{id}/rsvp")
    @PreAuthorize("hasRole('RESIDENT')")
    public ResponseEntity<Void> rsvpMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                            @PathVariable UUID id,
                                            @RequestBody Map<String, String> request) {
        communityService.rsvpMeeting(principal.societyId(), id, principal.userId(), request.get("response"));
        return ResponseEntity.ok().build();
    }

    // --- Meeting minutes (MT-003 / MT-004) ---

    public record MinutesUploadRequest(String contentType, long sizeBytes) {}

    public record MinutesRequest(String s3Key) {}

    @PostMapping("/admin/meetings/{id}/minutes-upload-url")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Map<String, String>> minutesUploadUrl(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                @PathVariable UUID id,
                                                                @RequestBody MinutesUploadRequest request) {
        return ResponseEntity.ok(communityService.minutesUploadUrl(principal.societyId(), id,
                request.contentType(), request.sizeBytes()));
    }

    @PostMapping("/admin/meetings/{id}/minutes")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Meeting> saveMinutes(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @PathVariable UUID id,
                                               @RequestBody MinutesRequest request) {
        return ResponseEntity.ok(communityService.saveMinutes(principal.societyId(), id, request.s3Key()));
    }

    @GetMapping("/meetings/{id}/minutes-url")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> minutesUrl(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                          @PathVariable UUID id) {
        return ResponseEntity.ok(communityService.minutesUrl(principal.societyId(), id));
    }

    // --- Discussions ---

    @GetMapping("/discussions")
    public ResponseEntity<List<Discussion>> getDiscussions(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getDiscussions(principal.societyId()));
    }

    @GetMapping("/discussions/{id}/replies")
    public ResponseEntity<List<DiscussionReply>> getDiscussionReplies(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                                      @PathVariable UUID id) {
        return ResponseEntity.ok(communityService.getDiscussionReplies(principal.societyId(), id));
    }

    /** Every committee role, the accountant and the auditor too, posts as the committee. */
    private static String authorType(ApartmentLedgerPrincipal principal) {
        return "ADMIN".equals(principal.userType()) ? "ADMIN" : "RESIDENT";
    }

    @PostMapping("/discussions")
    public ResponseEntity<Discussion> createDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                       @RequestBody Discussion discussion) {
        SecurityUtils.validateSocietyAccess(principal, discussion.getSocietyId());
        discussion.setSocietyId(principal.societyId());
        String authorType = authorType(principal);
        return ResponseEntity.ok(communityService.createDiscussion(discussion, principal.userId(), authorType));
    }

    @PostMapping("/discussions/{id}/replies")
    public ResponseEntity<DiscussionReply> replyToDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                             @PathVariable UUID id,
                                                             @RequestBody DiscussionReply reply) {
        reply.setDiscussionId(id);
        String authorType = authorType(principal);
        return ResponseEntity.ok(communityService.replyToDiscussion(principal.societyId(), reply, principal.userId(), authorType));
    }

    @DeleteMapping("/admin/discussions/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> removeDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @PathVariable UUID id) {
        communityService.removeDiscussion(principal.societyId(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/admin/discussions/{id}/pin")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> togglePinDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                    @PathVariable UUID id) {
        communityService.togglePinDiscussion(principal.societyId(), id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/discussions/{id}/close")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> toggleCloseDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                      @PathVariable UUID id) {
        communityService.toggleCloseDiscussion(principal.societyId(), id);
        return ResponseEntity.ok().build();
    }
}
