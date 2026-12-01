package com.agency.crm.system.repository;

import com.agency.crm.system.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Page<AuditLog> findByEntityAndEntityIdOrderByCreatedAtDesc(String entity, Long entityId, Pageable pageable);

    Page<AuditLog> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<AuditLog> findByActionOrderByCreatedAtDesc(AuditLog.Action action, Pageable pageable);

    @Query("""
           select a from AuditLog a
           where (:entity is null or a.entity = :entity)
             and (:userId is null or a.userId = :userId)
             and (:action is null or a.action = :action)
             and (:from is null or a.createdAt >= :from)
             and (:to is null or a.createdAt <= :to)
             and (:sensitiveOnly = false or a.sensitive = true)
           order by a.createdAt desc
           """)
    Page<AuditLog> search(@Param("entity") String entity,
                          @Param("userId") Long userId,
                          @Param("action") AuditLog.Action action,
                          @Param("from") Instant from,
                          @Param("to") Instant to,
                          @Param("sensitiveOnly") boolean sensitiveOnly,
                          Pageable pageable);

    /** Patient data access log (blueprint 7.8 / module 18). */
    @Query("""
           select a from AuditLog a
           where a.entity in :entities and a.entityId = :entityId
           order by a.createdAt desc
           """)
    List<AuditLog> findAccessTrail(@Param("entities") List<String> entities,
                                   @Param("entityId") Long entityId);

    @Modifying
    @Query("delete from AuditLog a where a.createdAt < :cutoff and a.sensitive = false")
    int deleteNonSensitiveBefore(@Param("cutoff") Instant cutoff);
}
