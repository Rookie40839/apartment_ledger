package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.PollOption;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface PollOptionRepository extends JpaRepository<PollOption, UUID> {
    List<PollOption> findByPollIdInOrderBySortOrderAsc(Collection<UUID> pollIds);

    /** Atomic increment so concurrent voters never overwrite each other's count. */
    @Modifying
    @Query("update PollOption o set o.voteCount = o.voteCount + 1 where o.id = :optionId and o.pollId = :pollId")
    int incrementVotes(@Param("optionId") UUID optionId, @Param("pollId") UUID pollId);
}
