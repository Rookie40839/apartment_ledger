package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.MeetingRsvp;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MeetingRsvpRepository extends JpaRepository<MeetingRsvp, UUID> {
    List<MeetingRsvp> findByMeetingId(UUID meetingId);
    List<MeetingRsvp> findByResidentIdAndMeetingIdIn(UUID residentId, java.util.Collection<UUID> meetingIds);
    Optional<MeetingRsvp> findByMeetingIdAndResidentId(UUID meetingId, UUID residentId);
}
