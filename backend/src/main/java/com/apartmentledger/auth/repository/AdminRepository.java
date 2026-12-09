package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AdminRepository extends JpaRepository<Admin, UUID> {

    Optional<Admin> findByEmail(String email);

    boolean existsByEmail(String email);

    long countBySocietyId(UUID societyId);

    Optional<Admin> findByIdAndSocietyId(UUID id, UUID societyId);

    java.util.List<Admin> findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
            UUID societyId, String status, java.util.Collection<String> roles);

    long countBySocietyIdAndStatusAndRoleIn(UUID societyId, String status, java.util.Collection<String> roles);
}
