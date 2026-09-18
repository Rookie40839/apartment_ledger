package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.entity.*;
import com.apartmentledger.operations.service.CommunityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/community")
@RequiredArgsConstructor
public class CommunityController {

    private final CommunityService communityService;

    // --- Notices ---

    @GetMapping("/notices")
    public ResponseEntity<List<Notice>> getNotices(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getActiveNotices(principal.societyId()));
    }

    @PostMapping("/admin/notices")
    public ResponseEntity<Notice> createNotice(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                               @RequestBody Notice notice) {
        notice.setSocietyId(principal.societyId());
        return ResponseEntity.ok(communityService.createNotice(notice, principal.userId()));
    }

    @DeleteMapping("/admin/notices/{id}")
    public ResponseEntity<Void> archiveNotice(@PathVariable UUID id) {
        communityService.archiveNotice(id);
        return ResponseEntity.ok().build();
    }

    // --- Meetings ---

    @GetMapping("/meetings")
    public ResponseEntity<List<Meeting>> getMeetings(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getMeetings(principal.societyId()));
    }

    @GetMapping("/meetings/{id}/rsvps")
    public ResponseEntity<List<MeetingRsvp>> getMeetingRsvps(@PathVariable UUID id) {
        return ResponseEntity.ok(communityService.getMeetingRsvps(id));
    }

    @PostMapping("/admin/meetings")
    public ResponseEntity<Meeting> scheduleMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                   @RequestBody Meeting meeting) {
        meeting.setSocietyId(principal.societyId());
        return ResponseEntity.ok(communityService.scheduleMeeting(meeting, principal.userId()));
    }

    @PostMapping("/resident/meetings/{id}/rsvp")
    public ResponseEntity<Void> rsvpMeeting(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                            @PathVariable UUID id,
                                            @RequestBody Map<String, String> request) {
        communityService.rsvpMeeting(id, principal.userId(), request.get("response"));
        return ResponseEntity.ok().build();
    }

    // --- Discussions ---

    @GetMapping("/discussions")
    public ResponseEntity<List<Discussion>> getDiscussions(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(communityService.getDiscussions(principal.societyId()));
    }

    @GetMapping("/discussions/{id}/replies")
    public ResponseEntity<List<DiscussionReply>> getDiscussionReplies(@PathVariable UUID id) {
        return ResponseEntity.ok(communityService.getDiscussionReplies(id));
    }

    @PostMapping("/discussions")
    public ResponseEntity<Discussion> createDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                       @RequestBody Discussion discussion) {
        discussion.setSocietyId(principal.societyId());
        String authorType = principal.role() != null && 
                (principal.role().equals("ROLE_ADMIN") || principal.role().equals("ROLE_SUPER_ADMIN"))
                ? "ADMIN" : "RESIDENT";
        return ResponseEntity.ok(communityService.createDiscussion(discussion, principal.userId(), authorType));
    }

    @PostMapping("/discussions/{id}/replies")
    public ResponseEntity<DiscussionReply> replyToDiscussion(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                             @PathVariable UUID id,
                                                             @RequestBody DiscussionReply reply) {
        reply.setDiscussionId(id);
        String authorType = principal.role() != null && 
                (principal.role().equals("ROLE_ADMIN") || principal.role().equals("ROLE_SUPER_ADMIN"))
                ? "ADMIN" : "RESIDENT";
        return ResponseEntity.ok(communityService.replyToDiscussion(reply, principal.userId(), authorType));
    }

    @PostMapping("/admin/discussions/{id}/pin")
    public ResponseEntity<Void> togglePinDiscussion(@PathVariable UUID id) {
        communityService.togglePinDiscussion(id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/discussions/{id}/close")
    public ResponseEntity<Void> toggleCloseDiscussion(@PathVariable UUID id) {
        communityService.toggleCloseDiscussion(id);
        return ResponseEntity.ok().build();
    }
}
