package com.apartmentledger.auth.repository;

import com.apartmentledger.auth.entity.Flat;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface FlatRepository extends JpaRepository<Flat, UUID> {

    List<Flat> findBySocietyId(UUID societyId);

    long countBySocietyId(UUID societyId);

    long countBySocietyIdAndStatus(UUID societyId, String status);

    List<Flat> findBySocietyIdAndStatus(UUID societyId, String status);

    /** The rule of the unique index flats_society_block_flat_key: a number is taken only within its own block. */
    @Query("select count(f) > 0 from Flat f where f.societyId = :societyId and f.flatNumber = :flatNumber "
            + "and upper(trim(coalesce(f.block, ''))) = upper(trim(coalesce(:block, ''))) "
            + "and (:except is null or f.id <> :except)")
    boolean isTaken(@Param("societyId") UUID societyId, @Param("block") String block,
                    @Param("flatNumber") String flatNumber, @Param("except") UUID except);

    /** After a resident leaves: the flat is vacant once nobody active lives in it. */
    @org.springframework.data.jpa.repository.Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Flat f set f.status = 'VACANT' where f.id = :id and not exists "
            + "(select r.id from Resident r where r.flatId = f.id and r.status = 'ACTIVE')")
    int markVacantIfEmpty(@Param("id") UUID id);

    /** Row lock that serialises every change to one flat's credit (refunds, advance applied to bills). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Flat f where f.id = :id")
    Optional<Flat> findByIdForUpdate(@Param("id") UUID id);
}
