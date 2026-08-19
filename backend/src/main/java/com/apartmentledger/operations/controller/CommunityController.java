package com.apartmentledger.operations.controller;

import com.apartmentledger.config.security.ApartmentLedgerPrincipal;
import com.apartmentledger.operations.dto.ElectionRequest;
import com.apartmentledger.operations.dto.ElectionResponse;
import com.apartmentledger.operations.dto.NominationRequest;
import com.apartmentledger.operations.dto.PollRequest;
import com.apartmentledger.operations.dto.PollResponse;
import com.apartmentledger.operations.entity.*;
import com.apartmentledger.operations.service.CommunityService;
import com.apartmentledger.operations.service.ElectionService;
import com.apartmentledger.operations.service.PollService;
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
    private final PollService pollService;
    private final ElectionService electionService;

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

    // --- Polls ---

    @PostMapping("/admin/polls")
    public ResponseEntity<PollResponse> createPoll(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                   @RequestBody PollRequest request) {
        return ResponseEntity.ok(pollService.createPoll(principal.societyId(), principal.userId(), request));
    }

    @GetMapping("/admin/polls")
    public ResponseEntity<List<PollResponse>> getAllPolls(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(pollService.getAllPolls(principal.societyId()));
    }

    @GetMapping("/polls")
    public ResponseEntity<List<PollResponse>> getActivePolls(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(pollService.getActivePolls(principal.societyId(), principal.userId()));
    }

    @PostMapping("/resident/polls/{pollId}/vote/{optionId}")
    public ResponseEntity<PollResponse> votePoll(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @PathVariable UUID pollId,
                                                 @PathVariable UUID optionId) {
        return ResponseEntity.ok(pollService.vote(pollId, optionId, principal.userId()));
    }

    @PostMapping("/admin/polls/{pollId}/close")
    public ResponseEntity<Void> closePoll(@PathVariable UUID pollId) {
        pollService.closePoll(pollId);
        return ResponseEntity.ok().build();
    }

    // --- Elections ---

    @PostMapping("/admin/elections")
    public ResponseEntity<ElectionResponse> createElection(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                           @RequestBody ElectionRequest request) {
        return ResponseEntity.ok(electionService.createElection(principal.societyId(), principal.userId(), request));
    }

    @GetMapping("/elections")
    public ResponseEntity<List<ElectionResponse>> getElections(@AuthenticationPrincipal ApartmentLedgerPrincipal principal) {
        return ResponseEntity.ok(electionService.getElections(principal.societyId(), principal.userId()));
    }

    @PostMapping("/admin/elections/{electionId}/status")
    public ResponseEntity<Void> updateElectionStatus(@PathVariable UUID electionId, @RequestParam String status) {
        electionService.updateStatus(electionId, status);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/resident/elections/{electionId}/positions/{positionId}/nominate")
    public ResponseEntity<Void> submitNomination(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                                 @PathVariable UUID electionId,
                                                 @PathVariable UUID positionId,
                                                 @RequestBody NominationRequest request) {
        electionService.submitNomination(electionId, positionId, principal.userId(), request);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/admin/elections/nominations/{nominationId}/status")
    public ResponseEntity<Void> updateNominationStatus(@PathVariable UUID nominationId, @RequestParam String status) {
        electionService.updateNominationStatus(nominationId, status);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/resident/elections/{electionId}/positions/{positionId}/nominations/{nominationId}/vote")
    public ResponseEntity<Void> voteElection(@AuthenticationPrincipal ApartmentLedgerPrincipal principal,
                                             @PathVariable UUID electionId,
                                             @PathVariable UUID positionId,
                                             @PathVariable UUID nominationId) {
        electionService.vote(electionId, positionId, nominationId, principal.userId());
        return ResponseEntity.ok().build();
    }
}
