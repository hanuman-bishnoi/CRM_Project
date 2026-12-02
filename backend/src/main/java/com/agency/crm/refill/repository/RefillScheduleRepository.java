package com.agency.crm.refill.repository;

import com.agency.crm.refill.entity.RefillSchedule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RefillScheduleRepository extends JpaRepository<RefillSchedule, Long>,
        JpaSpecificationExecutor<RefillSchedule> {

    Optional<RefillSchedule> findByIdAndDeletedAtIsNull(Long id);

    long countByStatusAndDeletedAtIsNull(RefillSchedule.Status status);

    /** Includes soft-deleted rows because (patient, medicine) is unique in the table. */
    Optional<RefillSchedule> findByPatientIdAndMedicineId(Long patientId, Long medicineId);

    List<RefillSchedule> findByPatientIdAndDeletedAtIsNullOrderByNextRefillDateAsc(Long patientId);

    /** Active schedules whose reminder window (refill date minus lead days) has opened. */
    @Query(value = """
            select * from refill_schedules s
            where s.tenant_id = :tenantId and s.deleted_at is null and s.status = 'ACTIVE'
              and s.next_refill_date - s.reminder_lead_days <= :today
              and (s.last_task_created_on is null
                   or s.last_task_created_on < s.next_refill_date - s.reminder_lead_days)
            order by s.next_refill_date
            """, nativeQuery = true)
    List<RefillSchedule> findReminderDue(@Param("tenantId") Long tenantId,
                                         @Param("today") LocalDate today);

    /** Schedules that went past their date with nothing dispensed. */
    @Query("""
           select s from RefillSchedule s
           where s.deletedAt is null and s.status = :status and s.nextRefillDate < :cutoff
           """)
    List<RefillSchedule> findOverdue(@Param("status") RefillSchedule.Status status,
                                     @Param("cutoff") LocalDate cutoff);

    default List<RefillSchedule> findActiveOverdue(LocalDate cutoff) {
        return findOverdue(RefillSchedule.Status.ACTIVE, cutoff);
    }

    @Query("""
           select count(s) from RefillSchedule s
           where s.deletedAt is null and s.status = :status and s.nextRefillDate <= :until
           """)
    long countDueUntil(@Param("status") RefillSchedule.Status status, @Param("until") LocalDate until);

    default long countActiveDueUntil(LocalDate until) {
        return countDueUntil(RefillSchedule.Status.ACTIVE, until);
    }
}
