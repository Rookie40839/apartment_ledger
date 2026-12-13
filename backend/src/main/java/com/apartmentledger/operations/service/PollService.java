package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.common.exception.ResourceNotFoundException;
import com.apartmentledger.operations.dto.CreatePollRequest;
import com.apartmentledger.operations.dto.PollView;
import com.apartmentledger.operations.entity.Poll;
import com.apartmentledger.operations.entity.PollBallot;
import com.apartmentledger.operations.entity.PollOption;
import com.apartmentledger.operations.repository.PollBallotRepository;
import com.apartmentledger.operations.repository.PollOptionRepository;
import com.apartmentledger.operations.repository.PollRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Anonymous polls, one vote per flat. A ballot row records that a flat voted; the choice is only counted.
 */
@Service
@RequiredArgsConstructor
public class PollService {

    public static final int MIN_OPTIONS = 2;
    public static final int MAX_OPTIONS = 10;
    public static final int MAX_TEXT = 200;

    private final PollRepository pollRepository;
    private final PollOptionRepository optionRepository;
    private final PollBallotRepository ballotRepository;
    private final ResidentRepository residentRepository;
    private final NotificationService notificationService;

    /** [flatId] is the caller's flat for a resident, or null for committee members (who always see results). */
    @Transactional(readOnly = true)
    public List<PollView> list(UUID societyId, UUID flatId) {
        List<Poll> polls = pollRepository.findBySocietyIdAndRemovedFalseOrderByCreatedAtDesc(societyId);
        if (polls.isEmpty()) return List.of();
        List<UUID> ids = polls.stream().map(Poll::getId).toList();
        Map<UUID, List<PollOption>> options = optionRepository.findByPollIdInOrderBySortOrderAsc(ids).stream()
                .collect(Collectors.groupingBy(PollOption::getPollId));
        Set<UUID> voted = flatId == null ? Set.of()
                : ballotRepository.findByFlatIdAndPollIdIn(flatId, ids).stream()
                        .map(PollBallot::getPollId).collect(Collectors.toSet());
        OffsetDateTime now = OffsetDateTime.now();
        List<PollView> out = new ArrayList<>();
        for (Poll p : polls) {
            out.add(toView(p, options.getOrDefault(p.getId(), List.of()), flatId == null, voted.contains(p.getId()), now));
        }
        return out;
    }

    @Auditable(module = "COMMUNITY", action = "CREATE_POLL")
    @Transactional
    public PollView create(UUID societyId, UUID adminId, CreatePollRequest req) {
        String title = clean(req.title());
        if (title.isEmpty() || title.length() > MAX_TEXT) {
            throw new BadRequestException("A poll needs a title of up to " + MAX_TEXT + " characters");
        }
        if (req.expiresAt() != null && !req.expiresAt().isAfter(OffsetDateTime.now())) {
            throw new BadRequestException("The closing time must be in the future");
        }
        List<String> texts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String raw : req.options() == null ? List.<String>of() : req.options()) {
            String t = clean(raw);
            if (t.isEmpty()) continue;
            if (t.length() > MAX_TEXT) throw new BadRequestException("Each option can be up to " + MAX_TEXT + " characters");
            if (!seen.add(t.toLowerCase())) throw new BadRequestException("Options must be different from each other");
            texts.add(t);
        }
        if (texts.size() < MIN_OPTIONS || texts.size() > MAX_OPTIONS) {
            throw new BadRequestException("A poll needs " + MIN_OPTIONS + " to " + MAX_OPTIONS + " options");
        }

        Poll poll = new Poll();
        poll.setSocietyId(societyId);
        poll.setTitle(title);
        String description = req.description() == null ? "" : req.description().trim();
        poll.setDescription(description.isEmpty() ? null : description);
        poll.setCreatedBy(adminId);
        poll.setExpiresAt(req.expiresAt());
        poll = pollRepository.save(poll);

        List<PollOption> saved = new ArrayList<>();
        for (int i = 0; i < texts.size(); i++) {
            PollOption o = new PollOption();
            o.setPollId(poll.getId());
            o.setText(texts.get(i));
            o.setSortOrder(i);
            saved.add(optionRepository.save(o));
        }

        notificationService.notifyActiveResidents(societyId, "NEW_POLL",
                "New poll: " + title, description.isEmpty() ? "Cast your vote." : description,
                "/community/polls/" + poll.getId());

        return toView(poll, saved, true, false, OffsetDateTime.now());
    }

    /** A poll of this society that has not been removed; anything else is 404. */
    private Poll livePoll(UUID societyId, UUID pollId) {
        return pollRepository.findByIdAndSocietyId(pollId, societyId)
                .filter(p -> !p.isRemoved())
                .orElseThrow(() -> new ResourceNotFoundException("Poll not found"));
    }

    /** DP-005: an admin removes a poll. Ballots and counts stay in the database for the record. */
    @Auditable(module = "COMMUNITY", action = "REMOVE_POLL")
    @Transactional
    public void remove(UUID societyId, UUID pollId) {
        Poll poll = livePoll(societyId, pollId);
        poll.setRemoved(true);
        pollRepository.save(poll);
    }

    @Auditable(module = "COMMUNITY", action = "CLOSE_POLL")
    @Transactional
    public void close(UUID societyId, UUID pollId) {
        Poll poll = livePoll(societyId, pollId);
        poll.setStatus("CLOSED");
        pollRepository.save(poll);
    }

    @Transactional
    public void vote(UUID societyId, UUID residentId, UUID pollId, UUID optionId) {
        Resident resident = residentRepository.findById(residentId)
                .orElseThrow(() -> new ForbiddenException("Only residents can vote"));
        if (!societyId.equals(resident.getSocietyId()) || !"ACTIVE".equals(resident.getStatus())) {
            throw new ForbiddenException("Only residents can vote");
        }
        Poll poll = livePoll(societyId, pollId);
        if (!poll.isOpen(OffsetDateTime.now())) {
            throw new BadRequestException("This poll is closed");
        }
        if (ballotRepository.existsByPollIdAndFlatId(pollId, resident.getFlatId())) {
            throw new ConflictException("Your flat has already voted in this poll");
        }

        PollBallot ballot = new PollBallot();
        ballot.setSocietyId(societyId);
        ballot.setPollId(pollId);
        ballot.setFlatId(resident.getFlatId());
        try {
            ballotRepository.saveAndFlush(ballot);
        } catch (DataIntegrityViolationException e) {
            throw new ConflictException("Your flat has already voted in this poll");
        }
        // The option must belong to this poll; a 0-row update means it does not, and rolls the ballot back.
        if (optionRepository.incrementVotes(optionId, pollId) != 1) {
            throw new BadRequestException("That option is not part of this poll");
        }
    }

    private PollView toView(Poll p, List<PollOption> options, boolean committee, boolean hasVoted, OffsetDateTime now) {
        boolean open = p.isOpen(now);
        boolean showResults = committee || hasVoted || !open;
        Integer total = showResults ? options.stream().mapToInt(PollOption::getVoteCount).sum() : null;
        List<PollView.Option> views = options.stream()
                .map(o -> new PollView.Option(o.getId(), o.getText(), showResults ? o.getVoteCount() : null))
                .toList();
        return new PollView(p.getId(), p.getTitle(), p.getDescription(), open, p.getExpiresAt(), p.getCreatedAt(),
                hasVoted, total, views);
    }

    private static String clean(String s) {
        return s == null ? "" : s.trim();
    }
}
