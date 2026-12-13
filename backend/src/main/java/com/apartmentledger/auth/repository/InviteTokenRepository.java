package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.InviteToken;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface InviteTokenRepository extends JpaRepository<InviteToken, UUID> {

    Optional<InviteToken> findByTokenHash(String tokenHash);

    /** Row lock for registration: two registrations racing on one invite are serialised here. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select i from InviteToken i where i.tokenHash = :tokenHash")
    Optional<InviteToken> findByTokenHashForUpdate(@org.springframework.data.repository.query.Param("tokenHash") String tokenHash);

    List<InviteToken> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
}
