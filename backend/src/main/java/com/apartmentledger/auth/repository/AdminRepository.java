package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AdminRepository extends JpaRepository<Admin, UUID> {

    @org.springframework.data.jpa.repository.Query("select a from Admin a where lower(a.email) = lower(:email)")
    Optional<Admin> findByEmail(@org.springframework.data.repository.query.Param("email") String email);

    @org.springframework.data.jpa.repository.Query("select count(a) > 0 from Admin a where lower(a.email) = lower(:email)")
    boolean existsByEmail(@org.springframework.data.repository.query.Param("email") String email);

    long countBySocietyId(UUID societyId);

    Optional<Admin> findByIdAndSocietyId(UUID id, UUID societyId);

    java.util.List<Admin> findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
            UUID societyId, String status, java.util.Collection<String> roles);

    long countBySocietyIdAndStatusAndRoleIn(UUID societyId, String status, java.util.Collection<String> roles);
}
