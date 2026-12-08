package com.apartmentledger.operations.repository;

import com.apartmentledger.operations.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    List<Notification> findByUserIdAndIsReadFalseOrderByCreatedAtDesc(UUID userId);
    Optional<Notification> findByIdAndSocietyIdAndUserId(UUID id, UUID societyId, UUID userId);
    Page<Notification> findBySocietyIdAndUserIdOrderByCreatedAtDesc(UUID societyId, UUID userId, Pageable pageable);
    long countBySocietyIdAndUserIdAndIsReadFalse(UUID societyId, UUID userId);

    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true WHERE n.societyId = :societyId AND n.userId = :userId AND n.isRead = false")
    int markAllAsRead(@Param("societyId") UUID societyId, @Param("userId") UUID userId);
}
