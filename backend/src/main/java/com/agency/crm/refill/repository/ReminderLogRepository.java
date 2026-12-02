package com.agency.crm.refill.repository;

import com.agency.crm.refill.entity.ReminderLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ReminderLogRepository extends JpaRepository<ReminderLog, Long> {

    Optional<ReminderLog> findByIdAndDeletedAtIsNull(Long id);

    Optional<ReminderLog> findByRefillScheduleIdAndDueDateAndReminderType(
            Long refillScheduleId, LocalDate dueDate, ReminderLog.ReminderType type);

    Optional<ReminderLog> findByTaskIdAndDeletedAtIsNull(Long taskId);

    List<ReminderLog> findByPatientIdAndDeletedAtIsNullOrderByDueDateDesc(Long patientId);

    Page<ReminderLog> findByStatusAndDeletedAtIsNullOrderByDueDateAsc(ReminderLog.Status status,
                                                                      Pageable pageable);

    Page<ReminderLog> findByAssignedToAndStatusAndDeletedAtIsNullOrderByDueDateAsc(
            Long assignedTo, ReminderLog.Status status, Pageable pageable);

    @Query("""
           select r.status, count(r) from ReminderLog r
           where r.deletedAt is null and r.dueDate between :from and :to
           group by r.status
           """)
    List<Object[]> countByStatusBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

    long countByCampaignIdAndDeletedAtIsNull(Long campaignId);

    long countByCampaignIdAndStatusAndDeletedAtIsNull(Long campaignId, ReminderLog.Status status);
}
