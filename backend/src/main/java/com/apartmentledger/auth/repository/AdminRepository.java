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

    // ---- FT5 ----
    java.util.List<Admin> findBySocietyIdAndStatusOrderByCreatedAtAsc(UUID societyId, String status);

    java.util.List<Admin> findByPlatformAdminTrueAndStatus(String status);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Admin a set a.platformAdmin = false where a.platformAdmin = true")
    int clearPlatformAdmins();

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update Admin a set a.platformAdmin = true where lower(a.email) in :emails")
    int markPlatformAdmins(@org.springframework.data.repository.query.Param("emails") java.util.Collection<String> emails);

    Optional<Admin> findByIdAndSocietyId(UUID id, UUID societyId);

    java.util.List<Admin> findBySocietyIdAndStatusAndRoleInOrderByFullNameAsc(
            UUID societyId, String status, java.util.Collection<String> roles);

    long countBySocietyIdAndStatusAndRoleIn(UUID societyId, String status, java.util.Collection<String> roles);
}
