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

    List<InviteToken> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
}
