package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.ShiftAssignment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface ShiftAssignmentRepository extends JpaRepository<ShiftAssignment, Long> {

    List<ShiftAssignment> findByEmployeeIdAndDeletedAtIsNullOrderByEffectiveFromDesc(Long employeeId);

    /** The shift an employee is on for a given date. */
    @Query("""
           select a from ShiftAssignment a
           where a.deletedAt is null and a.employeeId = :employeeId
             and a.effectiveFrom <= :date
             and (a.effectiveTo is null or a.effectiveTo >= :date)
           order by a.effectiveFrom desc
           """)
    List<ShiftAssignment> findActiveOn(@Param("employeeId") Long employeeId,
                                       @Param("date") LocalDate date);

    default Optional<ShiftAssignment> findCurrent(Long employeeId, LocalDate date) {
        return findActiveOn(employeeId, date).stream().findFirst();
    }

    @Query("""
           select a from ShiftAssignment a
           where a.deletedAt is null and a.effectiveFrom <= :date
             and (a.effectiveTo is null or a.effectiveTo >= :date)
           """)
    List<ShiftAssignment> findAllActiveOn(@Param("date") LocalDate date);

    long countByShiftIdAndDeletedAtIsNull(Long shiftId);
}
