package com.apartmentledger.operations.service;

import com.apartmentledger.auth.entity.Resident;
import com.apartmentledger.auth.repository.ResidentRepository;
import com.apartmentledger.common.exception.BadRequestException;
import com.apartmentledger.common.exception.ConflictException;
import com.apartmentledger.common.exception.ForbiddenException;
import com.apartmentledger.operations.dto.CreatePollRequest;
import com.apartmentledger.operations.dto.PollView;
import com.apartmentledger.operations.entity.Poll;
import com.apartmentledger.operations.entity.PollBallot;
import com.apartmentledger.operations.entity.PollOption;
import com.apartmentledger.operations.repository.PollBallotRepository;
import com.apartmentledger.operations.repository.PollOptionRepository;
import com.apartmentledger.operations.repository.PollRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PollServiceTest {

    @Mock PollRepository pollRepository;
    @Mock PollOptionRepository optionRepository;
    @Mock PollBallotRepository ballotRepository;
    @Mock ResidentRepository residentRepository;
    @Mock NotificationService notificationService;
    @InjectMocks PollService service;

    UUID societyId, residentId, flatId, pollId, optionId;
    Poll poll;
    Resident resident;

    @BeforeEach
    void setUp() {
        societyId = UUID.randomUUID();
        residentId = UUID.randomUUID();
        flatId = UUID.randomUUID();
        pollId = UUID.randomUUID();
        optionId = UUID.randomUUID();
        poll = new Poll();
        poll.setId(pollId);
        poll.setSocietyId(societyId);
        poll.setTitle("Paint colour");
        resident = new Resident();
        resident.setSocietyId(societyId);
        resident.setFlatId(flatId);
        resident.setStatus("ACTIVE");
    }

    private void residentVotes() {
        when(residentRepository.findById(residentId)).thenReturn(Optional.of(resident));
        when(pollRepository.findByIdAndSocietyId(pollId, societyId)).thenReturn(Optional.of(poll));
    }

    @Test
    void voteRecordsBallotAndCount() {
        residentVotes();
        when(ballotRepository.existsByPollIdAndFlatId(pollId, flatId)).thenReturn(false);
        when(optionRepository.incrementVotes(optionId, pollId)).thenReturn(1);
        service.vote(societyId, residentId, pollId, optionId);
        verify(ballotRepository).saveAndFlush(any(PollBallot.class));
        verify(optionRepository).incrementVotes(optionId, pollId);
    }

    @Test
    void secondVoteFromSameFlatIsRejected() {
        residentVotes();
        when(ballotRepository.existsByPollIdAndFlatId(pollId, flatId)).thenReturn(true);
        assertThrows(ConflictException.class, () -> service.vote(societyId, residentId, pollId, optionId));
        verify(optionRepository, never()).incrementVotes(any(), any());
    }

    @Test
    void raceOnUniqueConstraintIsReportedAsAlreadyVoted() {
        residentVotes();
        when(ballotRepository.existsByPollIdAndFlatId(pollId, flatId)).thenReturn(false);
        when(ballotRepository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("dup"));
        assertThrows(ConflictException.class, () -> service.vote(societyId, residentId, pollId, optionId));
        verify(optionRepository, never()).incrementVotes(any(), any());
    }

    @Test
    void optionFromAnotherPollIsRejected() {
        residentVotes();
        when(ballotRepository.existsByPollIdAndFlatId(pollId, flatId)).thenReturn(false);
        when(optionRepository.incrementVotes(optionId, pollId)).thenReturn(0);
        assertThrows(BadRequestException.class, () -> service.vote(societyId, residentId, pollId, optionId));
    }

    @Test
    void closedAndExpiredPollsRejectVotes() {
        poll.setStatus("CLOSED");
        residentVotes();
        assertThrows(BadRequestException.class, () -> service.vote(societyId, residentId, pollId, optionId));

        poll.setStatus("ACTIVE");
        poll.setExpiresAt(OffsetDateTime.now().minusMinutes(1));
        assertThrows(BadRequestException.class, () -> service.vote(societyId, residentId, pollId, optionId));
        verify(ballotRepository, never()).saveAndFlush(any());
    }

    @Test
    void residentOfAnotherSocietyOrInactiveCannotVote() {
        resident.setSocietyId(UUID.randomUUID());
        when(residentRepository.findById(residentId)).thenReturn(Optional.of(resident));
        assertThrows(ForbiddenException.class, () -> service.vote(societyId, residentId, pollId, optionId));

        resident.setSocietyId(societyId);
        resident.setStatus("INACTIVE");
        assertThrows(ForbiddenException.class, () -> service.vote(societyId, residentId, pollId, optionId));
        verifyNoInteractions(ballotRepository);
    }

    @Test
    void createRejectsBadOptionsAndPastExpiry() {
        UUID admin = UUID.randomUUID();
        assertThrows(BadRequestException.class, () -> service.create(societyId, admin,
                new CreatePollRequest("T", null, null, List.of("Only one"))));
        assertThrows(BadRequestException.class, () -> service.create(societyId, admin,
                new CreatePollRequest("T", null, null, List.of("Yes", " yes "))));
        assertThrows(BadRequestException.class, () -> service.create(societyId, admin,
                new CreatePollRequest("  ", null, null, List.of("A", "B"))));
        assertThrows(BadRequestException.class, () -> service.create(societyId, admin,
                new CreatePollRequest("T", null, OffsetDateTime.now().minusDays(1), List.of("A", "B"))));
        verify(pollRepository, never()).save(any());
    }

    @Test
    void createKeepsOptionOrderAndNotifiesResidents() {
        UUID admin = UUID.randomUUID();
        when(pollRepository.save(any(Poll.class))).thenAnswer(i -> {
            Poll p = i.getArgument(0);
            p.setId(pollId);
            return p;
        });
        when(optionRepository.save(any(PollOption.class))).thenAnswer(i -> i.getArgument(0));
        PollView v = service.create(societyId, admin, new CreatePollRequest("Colour", " ", null, List.of("Blue", "Green", "")));
        assertEquals(List.of("Blue", "Green"), v.options().stream().map(PollView.Option::text).toList());
        assertNotNull(v.totalVotes(), "committee sees results");
        verify(notificationService).sendNotification(eq(societyId), isNull(), eq("RESIDENT"), eq("NEW_POLL"), any(), any(), any(), isNull());
    }

    @Test
    void residentSeesNoCountsUntilFlatHasVotedOrPollEnds() {
        PollOption o = new PollOption();
        o.setId(optionId);
        o.setPollId(pollId);
        o.setText("Blue");
        o.setVoteCount(7);
        when(pollRepository.findBySocietyIdOrderByCreatedAtDesc(societyId)).thenReturn(List.of(poll));
        when(optionRepository.findByPollIdInOrderBySortOrderAsc(any())).thenReturn(List.of(o));
        when(ballotRepository.findByFlatIdAndPollIdIn(eq(flatId), any())).thenReturn(List.of());

        PollView before = service.list(societyId, flatId).get(0);
        assertFalse(before.hasVoted());
        assertNull(before.totalVotes());
        assertNull(before.options().get(0).votes());

        PollBallot b = new PollBallot();
        b.setPollId(pollId);
        when(ballotRepository.findByFlatIdAndPollIdIn(eq(flatId), any())).thenReturn(List.of(b));
        PollView after = service.list(societyId, flatId).get(0);
        assertTrue(after.hasVoted());
        assertEquals(7, after.options().get(0).votes());
        assertEquals(7, after.totalVotes());
    }
}
