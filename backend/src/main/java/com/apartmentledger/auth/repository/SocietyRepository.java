package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Society;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface SocietyRepository extends JpaRepository<Society, UUID> {

    Optional<Society> findByAptCodePrefix(String aptCodePrefix);

    @Query("SELECT CASE WHEN COUNT(s) > 0 THEN true ELSE false END FROM Society s WHERE s.addressPin = :pin AND LOWER(s.name) = LOWER(:name)")
    boolean existsByPinAndName(String pin, String name);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM Society s WHERE s.id = :id")
    Optional<Society> findByIdForUpdate(UUID id);

    /** FT5: societies waiting for a platform admin, oldest first. */
    java.util.List<Society> findByStatusOrderByCreatedAtAsc(String status);
}
