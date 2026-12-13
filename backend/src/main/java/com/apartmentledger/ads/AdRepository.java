package com.apartmentledger.ads;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface AdRepository extends JpaRepository<Ad, UUID> {

    /** Ads running on [day] for this placement, for one society or for all. RLS applies the same rule. */
    @Query("""
            select a from Ad a
            where a.active = true and a.placement = :placement
              and a.startsOn <= :day and a.endsOn >= :day
              and (a.societyId is null or a.societyId = :societyId)
            """)
    List<Ad> findRunning(@Param("societyId") UUID societyId, @Param("placement") String placement, @Param("day") LocalDate day);

    List<Ad> findAllByOrderByCreatedAtDesc();
}
