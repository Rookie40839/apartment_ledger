package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.config.security.SecurityUtils;
import com.apartmentledger.operations.entity.*;
import com.apartmentledger.operations.service.CommunityService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping(value = "/api/v1/community", produces = MediaType.APPLICATION_JSON_VALUE)
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityService communityService;

    // What a caller may send. Never the entities: saving one that carries an existing id would
    // overwrite that row, whoever wrote it.

    public record NoticeRequest(UUID societyId, @NotBlank @Size(max = 200) String title, @NotBlank String body,
                                @Size(max = 500) String attachmentS3Key, LocalDate expiryDate, boolean urgent) {}

    public record MeetingRequest(UUID societyId, @NotBlank @Size(max = 200) String title,
                                 @NotNull OffsetDateTime scheduledAt, @Size(max = 300) String venue, String agenda) {}

    public record DiscussionRequest(UUID societyId, @NotBlank @Size(max = 200) String title, @NotBlank String body) {}

    public record ReplyRequest(@NotBlank String body) {}

    /** {@code replyId} is null when the discussion itself is reported. */
    public record ReportRequest(UUID replyId, @NotBlank @Size(max = 500) String reason) {}

    // --- Notices ---

    @GetMapping("/notices")
    public ResponseEntity<List<Notice>> getNotices(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getActiveNotices(principal.societyId()));
    }

    @PostMapping("/admin/notices")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Notice> createNotice(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @Valid @RequestBody NoticeRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.societyId());
        Notice notice = Notice.builder().societyId(principal.societyId()).title(request.title()).body(request.body())
                .attachmentS3Key(request.attachmentS3Key()).expiryDate(request.expiryDate()).isUrgent(request.urgent()).build();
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
        return ResponseEntity.ok("RESIDENT".equals(principal.userType())
                ? communityService.getMeetingsForResident(principal.societyId(), q, principal.userId())
                : communityService.getMeetings(principal.societyId(), q));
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
                                                   @Valid @RequestBody MeetingRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.societyId());
        Meeting meeting = Meeting.builder().societyId(principal.societyId()).title(request.title())
                .scheduledAt(request.scheduledAt()).venue(request.venue()).agenda(request.agenda()).build();
        return ResponseEntity.ok(communityService.scheduleMeeting(meeting, principal.userId()));
    }

    @PutMapping("/admin/meetings/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Meeting> updateMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @PathVariable UUID id, @Valid @RequestBody MeetingRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.societyId());
        Meeting changes = Meeting.builder().title(request.title()).scheduledAt(request.scheduledAt())
                .venue(request.venue()).agenda(request.agenda()).build();
        return ResponseEntity.ok(communityService.updateMeeting(principal.societyId(), id, changes));
    }

    @DeleteMapping("/admin/meetings/{id}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> cancelMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                              @PathVariable UUID id) {
        communityService.cancelMeeting(principal.societyId(), id);
        return ResponseEntity.noContent().build();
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
                                                       @Valid @RequestBody DiscussionRequest request) {
        SecurityUtils.validateSocietyAccess(principal, request.societyId());
        Discussion discussion = Discussion.builder().societyId(principal.societyId())
                .title(request.title()).body(request.body()).build();
        String authorType = authorType(principal);
        return ResponseEntity.ok(communityService.createDiscussion(discussion, principal.userId(), authorType));
    }

    @PostMapping("/discussions/{id}/replies")
    public ResponseEntity<DiscussionReply> replyToDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                             @PathVariable UUID id,
                                                             @Valid @RequestBody ReplyRequest request) {
        DiscussionReply reply = DiscussionReply.builder().discussionId(id).body(request.body()).build();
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

    @PostMapping("/discussions/{id}/report")
    public ResponseEntity<Void> reportContent(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                              @PathVariable UUID id,
                                              @Valid @RequestBody ReportRequest request) {
        communityService.reportContent(principal.societyId(), principal.userId(), id, request.replyId(), request.reason());
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/admin/discussions/{id}/replies/{replyId}")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN', 'ADMIN')")
    public ResponseEntity<Void> removeReply(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                            @PathVariable UUID id, @PathVariable UUID replyId) {
        communityService.removeReply(principal.societyId(), id, replyId);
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
