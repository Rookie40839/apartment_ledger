package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Meeting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface MeetingRepository extends JpaRepository<Meeting, UUID> {
    List<Meeting> findBySocietyIdOrderByScheduledAtDesc(UUID societyId);
    List<Meeting> findBySocietyIdOrderByScheduledAtAsc(UUID societyId);
    Optional<Meeting> findByIdAndSocietyId(UUID id, UUID societyId);
    /** Meetings starting in [from, to). */
    List<Meeting> findBySocietyIdAndScheduledAtGreaterThanEqualAndScheduledAtLessThan(UUID societyId,
            java.time.OffsetDateTime from, java.time.OffsetDateTime to);
}
