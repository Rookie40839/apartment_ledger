package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Resident;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface ResidentRepository extends JpaRepository<Resident, UUID> {

    @org.springframework.data.jpa.repository.Query("select r from Resident r where lower(r.email) = lower(:email)")
    Optional<Resident> findByEmail(@org.springframework.data.repository.query.Param("email") String email);

    @org.springframework.data.jpa.repository.Query("select count(r) > 0 from Resident r where lower(r.email) = lower(:email)")
    boolean existsByEmail(@org.springframework.data.repository.query.Param("email") String email);

    Optional<Resident> findByAptCode(String aptCode);


    Optional<Resident> findByMobile(String mobile);

    java.util.List<Resident> findByFlatId(UUID flatId);

    java.util.List<Resident> findByFlatIdAndStatus(UUID flatId, String status);

    java.util.List<Resident> findBySocietyId(UUID societyId);

    java.util.List<Resident> findBySocietyIdAndStatus(UUID societyId, String status);

    long countBySocietyIdAndStatus(UUID societyId, String status);

    // ---- FT5 ----
    java.util.List<Resident> findBySocietyIdAndStatusOrderByCreatedAtAsc(UUID societyId, String status);

    Optional<Resident> findByIdAndSocietyId(UUID id, UUID societyId);
}
