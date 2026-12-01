package com.agency.crm.communication.repository;

import com.agency.crm.communication.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadFalseAndDeletedAtIsNullOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndTypeInAndDeletedAtIsNullOrderByCreatedAtDesc(
            Long userId, List<Notification.Type> types, Pageable pageable);

    long countByUserIdAndReadFalseAndDeletedAtIsNull(Long userId);

    @Query("""
           select count(n) > 0 from Notification n
           where n.userId = :userId and n.type = :type
             and (:refType is null or n.refType = :refType)
             and (:refId is null or n.refId = :refId)
             and n.createdAt > :since
           """)
    boolean existsRecentDuplicate(@Param("userId") Long userId,
                                  @Param("type") Notification.Type type,
                                  @Param("refType") String refType,
                                  @Param("refId") Long refId,
                                  @Param("since") Instant since);

    @Modifying
    @Query("update Notification n set n.read = true, n.readAt = :now "
            + "where n.userId = :userId and n.id in :ids and n.read = false")
    int markRead(@Param("userId") Long userId, @Param("ids") List<Long> ids, @Param("now") Instant now);

    @Modifying
    @Query("update Notification n set n.read = true, n.readAt = :now "
            + "where n.userId = :userId and n.read = false")
    int markAllRead(@Param("userId") Long userId, @Param("now") Instant now);

    @Modifying
    @Query("delete from Notification n where n.createdAt < :cutoff and n.read = true")
    int deleteReadBefore(@Param("cutoff") Instant cutoff);
}
