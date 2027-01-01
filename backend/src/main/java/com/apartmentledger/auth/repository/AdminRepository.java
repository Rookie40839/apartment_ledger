package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface AdminRepository extends JpaRepository<Admin, UUID> {

    /** W6: an email can have rejected rows besides its one account, so the account comes first, then the latest rejection. */
    @org.springframework.data.jpa.repository.Query("select a from Admin a where lower(a.email) = lower(:email) "
            + "order by case when a.status = 'REJECTED' then 1 else 0 end, a.createdAt desc")
    java.util.List<Admin> findAllByEmail(@org.springframework.data.repository.query.Param("email") String email);

    default Optional<Admin> findByEmail(String email) {
        return findAllByEmail(email).stream().findFirst();
    }

    /** True when the email has an account. Rejected registrations do not count. */
    @org.springframework.data.jpa.repository.Query("select count(a) > 0 from Admin a "
            + "where lower(a.email) = lower(:email) and a.status <> 'REJECTED'")
    boolean existsByEmail(@org.springframework.data.repository.query.Param("email") String email);

    long countBySocietyId(UUID societyId);
    long countBySocietyIdAndStatus(UUID societyId, String status);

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
