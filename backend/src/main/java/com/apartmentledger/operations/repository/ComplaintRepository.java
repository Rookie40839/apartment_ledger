package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Complaint;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ComplaintRepository extends JpaRepository<Complaint, UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<Complaint> {
    long countBySocietyId(UUID societyId);
    long countBySocietyIdAndStatusIn(UUID societyId, java.util.Collection<String> statuses);

    interface GroupCount<K> {
        K getGroupKey();

        long getGroupSize();
    }

    @org.springframework.data.jpa.repository.Query(
            "select c.status as groupKey, count(c) as groupSize from Complaint c where c.societyId = :societyId group by c.status")
    List<GroupCount<String>> countByStatus(@org.springframework.data.repository.query.Param("societyId") UUID societyId);

    @org.springframework.data.jpa.repository.Query("select c.categoryId as groupKey, count(c) as groupSize from Complaint c "
            + "where c.societyId = :societyId and c.status = 'OPEN' group by c.categoryId")
    List<GroupCount<UUID>> countOpenByCategory(@org.springframework.data.repository.query.Param("societyId") UUID societyId);

    /**
     * Whole hours from filing to resolving, averaged; null when nothing was resolved. A complaint closed without
     * being worked on carries the closing time as its resolved_at (it starts the reopen window); it was never
     * resolved, so it does not count.
     */
    @org.springframework.data.jpa.repository.Query(nativeQuery = true, value = """
            select cast(avg(trunc(extract(epoch from (c.resolved_at - c.created_at)) / 3600)) as double precision)
              from complaints c
             where c.society_id = :societyId and c.resolved_at is not null and c.resolved_at is distinct from c.closed_at""")
    Double averageResolutionHours(@org.springframework.data.repository.query.Param("societyId") UUID societyId);

    List<Complaint> findBySocietyIdOrderByCreatedAtDesc(UUID societyId);
    long countBySocietyIdAndCreatedAtGreaterThanEqual(UUID societyId, java.time.OffsetDateTime from);
    boolean existsByCategoryId(UUID categoryId);
    List<Complaint> findByResidentIdOrderByCreatedAtDesc(UUID residentId);
}
