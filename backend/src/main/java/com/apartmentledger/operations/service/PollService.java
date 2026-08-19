package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.operations.dto.PollOptionDto;
import com.apartmentledger.operations.dto.PollRequest;
import com.apartmentledger.operations.dto.PollResponse;
import com.apartmentledger.operations.entity.Poll;
import com.apartmentledger.operations.entity.PollOption;
import com.apartmentledger.operations.entity.PollVote;
import com.apartmentledger.operations.repository.PollOptionRepository;
import com.apartmentledger.operations.repository.PollRepository;
import com.apartmentledger.operations.repository.PollVoteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Slf4j
public class PollService {

    private final PollRepository pollRepository;
    private final PollOptionRepository pollOptionRepository;
    private final PollVoteRepository pollVoteRepository;

    @Auditable(module = "COMMUNITY", action = "CREATE_POLL")
    @Transactional
    public PollResponse createPoll(UUID societyId, UUID adminId, PollRequest request) {
        Poll poll = new Poll();
        poll.setSocietyId(societyId);
        poll.setTitle(request.getTitle());
        poll.setDescription(request.getDescription());
        poll.setAnonymous(request.isAnonymous());
        poll.setCreatedBy(adminId);
        poll.setExpiresAt(request.getExpiresAt());
        
        Poll savedPoll = pollRepository.save(poll);

        List<PollOption> savedOptions = request.getOptions().stream().map(optText -> {
            PollOption option = new PollOption();
            option.setPollId(savedPoll.getId());
            option.setText(optText);
            option.setVoteCount(0);
            return pollOptionRepository.save(option);
        }).collect(Collectors.toList());

        return mapToResponse(savedPoll, savedOptions, adminId);
    }

    public List<PollResponse> getActivePolls(UUID societyId, UUID residentId) {
        return pollRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .filter(p -> "ACTIVE".equals(p.getStatus()))
                .filter(p -> p.getExpiresAt() == null || p.getExpiresAt().isAfter(OffsetDateTime.now()))
                .map(p -> {
                    List<PollOption> options = pollOptionRepository.findByPollId(p.getId());
                    return mapToResponse(p, options, residentId);
                })
                .collect(Collectors.toList());
    }

    public List<PollResponse> getAllPolls(UUID societyId) {
        return pollRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .map(p -> {
                    List<PollOption> options = pollOptionRepository.findByPollId(p.getId());
                    return mapToResponse(p, options, null);
                })
                .collect(Collectors.toList());
    }

    @Auditable(module = "COMMUNITY", action = "VOTE_POLL")
    @Transactional
    public PollResponse vote(UUID pollId, UUID optionId, UUID residentId) {
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Poll not found"));

        if (!"ACTIVE".equals(poll.getStatus()) || (poll.getExpiresAt() != null && poll.getExpiresAt().isBefore(OffsetDateTime.now()))) {
            throw new IllegalStateException("Poll is closed or expired");
        }

        if (pollVoteRepository.existsByPollIdAndResidentId(pollId, residentId)) {
            throw new IllegalStateException("User has already voted in this poll");
        }

        PollOption option = pollOptionRepository.findById(optionId)
                .orElseThrow(() -> new IllegalArgumentException("Option not found"));

        if (!option.getPollId().equals(pollId)) {
            throw new IllegalArgumentException("Option does not belong to this poll");
        }

        PollVote vote = new PollVote();
        vote.setPollId(pollId);
        vote.setOptionId(optionId);
        vote.setResidentId(residentId);
        pollVoteRepository.save(vote);

        option.setVoteCount(option.getVoteCount() + 1);
        pollOptionRepository.save(option);

        List<PollOption> options = pollOptionRepository.findByPollId(pollId);
        return mapToResponse(poll, options, residentId);
    }

    @Auditable(module = "COMMUNITY", action = "CLOSE_POLL")
    @Transactional
    public void closePoll(UUID pollId) {
        Poll poll = pollRepository.findById(pollId)
                .orElseThrow(() -> new IllegalArgumentException("Poll not found"));
        poll.setStatus("CLOSED");
        pollRepository.save(poll);
    }

    private PollResponse mapToResponse(Poll poll, List<PollOption> options, UUID residentId) {
        PollResponse res = new PollResponse();
        res.setId(poll.getId());
        res.setTitle(poll.getTitle());
        res.setDescription(poll.getDescription());
        res.setAnonymous(poll.isAnonymous());
        res.setStatus(poll.getStatus());
        res.setExpiresAt(poll.getExpiresAt());
        res.setCreatedAt(poll.getCreatedAt());

        res.setOptions(options.stream().map(o -> {
            PollOptionDto dto = new PollOptionDto();
            dto.setId(o.getId());
            dto.setText(o.getText());
            dto.setVoteCount(o.getVoteCount());
            return dto;
        }).collect(Collectors.toList()));

        if (residentId != null) {
            Optional<PollVote> userVote = pollVoteRepository.findByPollIdAndResidentId(poll.getId(), residentId);
            if (userVote.isPresent()) {
                res.setHasVoted(true);
                // Even if anonymous, we can tell the user what they voted for if requested by themselves
                res.setSelectedOptionId(userVote.get().getOptionId());
            } else {
                res.setHasVoted(false);
            }
        }
        
        return res;
    }
}
