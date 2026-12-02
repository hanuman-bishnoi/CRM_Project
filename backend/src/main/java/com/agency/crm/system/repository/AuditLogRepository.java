package com.agency.crm.system.repository;

import com.agency.crm.system.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    Page<AuditLog> findByEntityAndEntityIdOrderByCreatedAtDesc(String entity, Long entityId, Pageable pageable);

    Page<AuditLog> findByUserIdOrderByCreatedAtDesc(Long userId, Pageable pageable);

    Page<AuditLog> findByActionOrderByCreatedAtDesc(AuditLog.Action action, Pageable pageable);

    /** Patient data access log (blueprint 7.8 / module 18). */
    @Query("""
           select a from AuditLog a
           where a.sensitive = true and a.action in :actions
             and ((a.entity in ('Patient', 'PatientCondition', 'PatientAllergy') and a.entityId = :patientId)
               or (a.entity = 'Prescription' and exists (
                   select 1 from Prescription p where p.id = a.entityId
                   and p.tenantId = a.tenantId and p.patientId = :patientId)))
           order by a.createdAt desc, a.id desc
           """)
    Page<AuditLog> findAccessTrail(@Param("patientId") Long patientId,
                                   @Param("actions") List<AuditLog.Action> actions, Pageable pageable);

    @Modifying
    @Query("delete from AuditLog a where a.createdAt < :cutoff and a.sensitive = false")
    int deleteNonSensitiveBefore(@Param("cutoff") Instant cutoff);
}
