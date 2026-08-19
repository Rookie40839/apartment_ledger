package com.apartmentledger.operations.service;

import com.apartmentledger.common.audit.Auditable;
import com.apartmentledger.operations.dto.ElectionRequest;
import com.apartmentledger.operations.dto.ElectionResponse;
import com.apartmentledger.operations.dto.NominationRequest;
import com.apartmentledger.operations.entity.Election;
import com.apartmentledger.operations.entity.ElectionPosition;
import com.apartmentledger.operations.entity.ElectionVote;
import com.apartmentledger.operations.entity.Nomination;
import com.apartmentledger.operations.repository.ElectionPositionRepository;
import com.apartmentledger.operations.repository.ElectionRepository;
import com.apartmentledger.operations.repository.ElectionVoteRepository;
import com.apartmentledger.operations.repository.NominationRepository;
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
public class ElectionService {

    private final ElectionRepository electionRepository;
    private final ElectionPositionRepository positionRepository;
    private final NominationRepository nominationRepository;
    private final ElectionVoteRepository voteRepository;

    @Auditable(module = "COMMUNITY", action = "CREATE_ELECTION")
    @Transactional
    public ElectionResponse createElection(UUID societyId, UUID adminId, ElectionRequest request) {
        Election election = new Election();
        election.setSocietyId(societyId);
        election.setTitle(request.getTitle());
        election.setDescription(request.getDescription());
        election.setNominationStartDate(request.getNominationStartDate());
        election.setNominationEndDate(request.getNominationEndDate());
        election.setVotingStartDate(request.getVotingStartDate());
        election.setVotingEndDate(request.getVotingEndDate());
        election.setCreatedBy(adminId);
        
        Election saved = electionRepository.save(election);

        request.getPositions().forEach(posReq -> {
            ElectionPosition pos = new ElectionPosition();
            pos.setElectionId(saved.getId());
            pos.setTitle(posReq.getTitle());
            pos.setDescription(posReq.getDescription());
            pos.setMaxWinners(posReq.getMaxWinners());
            positionRepository.save(pos);
        });

        return getElection(saved.getId(), null);
    }

    public List<ElectionResponse> getElections(UUID societyId, UUID residentId) {
        return electionRepository.findBySocietyIdOrderByCreatedAtDesc(societyId).stream()
                .map(e -> getElection(e.getId(), residentId))
                .collect(Collectors.toList());
    }

    public ElectionResponse getElection(UUID electionId, UUID residentId) {
        Election election = electionRepository.findById(electionId)
                .orElseThrow(() -> new IllegalArgumentException("Election not found"));

        List<ElectionPosition> positions = positionRepository.findByElectionId(electionId);
        List<Nomination> nominations = nominationRepository.findByElectionId(electionId);

        ElectionResponse res = new ElectionResponse();
        res.setId(election.getId());
        res.setTitle(election.getTitle());
        res.setDescription(election.getDescription());
        res.setNominationStartDate(election.getNominationStartDate());
        res.setNominationEndDate(election.getNominationEndDate());
        res.setVotingStartDate(election.getVotingStartDate());
        res.setVotingEndDate(election.getVotingEndDate());
        res.setStatus(election.getStatus());

        res.setPositions(positions.stream().map(p -> {
            ElectionResponse.PositionResponse posRes = new ElectionResponse.PositionResponse();
            posRes.setId(p.getId());
            posRes.setTitle(p.getTitle());
            posRes.setDescription(p.getDescription());
            posRes.setMaxWinners(p.getMaxWinners());
            
            posRes.setNominations(nominations.stream()
                .filter(n -> n.getPositionId().equals(p.getId()))
                .map(n -> {
                    ElectionResponse.NominationResponse nRes = new ElectionResponse.NominationResponse();
                    nRes.setId(n.getId());
                    nRes.setCandidateId(n.getCandidateId());
                    nRes.setManifesto(n.getManifesto());
                    nRes.setStatus(n.getStatus());
                    nRes.setVoteCount(n.getVoteCount());
                    return nRes;
                }).collect(Collectors.toList()));

            if (residentId != null) {
                posRes.setHasVoted(voteRepository.existsByPositionIdAndResidentId(p.getId(), residentId));
            }

            return posRes;
        }).collect(Collectors.toList()));

        return res;
    }

    @Auditable(module = "COMMUNITY", action = "SUBMIT_NOMINATION")
    @Transactional
    public void submitNomination(UUID electionId, UUID positionId, UUID residentId, NominationRequest request) {
        Election election = electionRepository.findById(electionId)
                .orElseThrow(() -> new IllegalArgumentException("Election not found"));
        
        // Validation could check if nomination period is open based on status and dates
        
        Nomination nomination = new Nomination();
        nomination.setElectionId(electionId);
        nomination.setPositionId(positionId);
        nomination.setCandidateId(residentId);
        nomination.setManifesto(request.getManifesto());
        nominationRepository.save(nomination);
    }

    @Auditable(module = "COMMUNITY", action = "UPDATE_NOMINATION_STATUS")
    @Transactional
    public void updateNominationStatus(UUID nominationId, String status) {
        Nomination nomination = nominationRepository.findById(nominationId)
                .orElseThrow(() -> new IllegalArgumentException("Nomination not found"));
        nomination.setStatus(status);
        nominationRepository.save(nomination);
    }

    @Auditable(module = "COMMUNITY", action = "VOTE_ELECTION")
    @Transactional
    public void vote(UUID electionId, UUID positionId, UUID nominationId, UUID residentId) {
        // Validation for open voting period can go here
        
        if (voteRepository.existsByPositionIdAndResidentId(positionId, residentId)) {
            throw new IllegalStateException("Already voted for this position");
        }

        Nomination nomination = nominationRepository.findById(nominationId)
                .orElseThrow(() -> new IllegalArgumentException("Nomination not found"));
        
        if (!"APPROVED".equals(nomination.getStatus())) {
            throw new IllegalStateException("Can only vote for approved candidates");
        }

        ElectionVote vote = new ElectionVote();
        vote.setElectionId(electionId);
        vote.setPositionId(positionId);
        vote.setNominationId(nominationId);
        vote.setResidentId(residentId);
        voteRepository.save(vote);

        nomination.setVoteCount(nomination.getVoteCount() + 1);
        nominationRepository.save(nomination);
    }

    @Auditable(module = "COMMUNITY", action = "UPDATE_ELECTION_STATUS")
    @Transactional
    public void updateStatus(UUID electionId, String status) {
        Election election = electionRepository.findById(electionId)
                .orElseThrow(() -> new IllegalArgumentException("Election not found"));
        election.setStatus(status);
        electionRepository.save(election);
    }
}
