package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.Attendance;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    Optional<Attendance> findByIdAndDeletedAtIsNull(Long id);

    /** Enforces the "no two clock-ins in one day" rule together with the DB unique index. */
    Optional<Attendance> findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(
            Long employeeId, LocalDate attendanceDate);

    List<Attendance> findByEmployeeIdAndAttendanceDateBetweenAndDeletedAtIsNullOrderByAttendanceDateAsc(
            Long employeeId, LocalDate from, LocalDate to);

    Page<Attendance> findByAttendanceDateAndDeletedAtIsNull(LocalDate date, Pageable pageable);

    List<Attendance> findByAttendanceDateAndDeletedAtIsNull(LocalDate date);

    long countByAttendanceDateAndStatusAndDeletedAtIsNull(LocalDate date, Attendance.Status status);

    long countByAttendanceDateAndLateTrueAndDeletedAtIsNull(LocalDate date);

    @Query("""
           select count(a) from Attendance a
           where a.deletedAt is null and a.attendanceDate = :date
             and (:employeeIds is null or a.employeeId in :employeeIds)
             and a.status = :status
           """)
    long countByDateAndStatus(@Param("date") LocalDate date,
                              @Param("status") Attendance.Status status,
                              @Param("employeeIds") List<Long> employeeIds);

    @Query("""
           select a.status, count(a) from Attendance a
           where a.deletedAt is null and a.attendanceDate between :from and :to
             and (:employeeIds is null or a.employeeId in :employeeIds)
           group by a.status
           """)
    List<Object[]> summaryBetween(@Param("from") LocalDate from,
                                  @Param("to") LocalDate to,
                                  @Param("employeeIds") List<Long> employeeIds);

    @Query("""
           select a from Attendance a
           where a.deletedAt is null and a.attendanceDate between :from and :to
             and (:employeeIds is null or a.employeeId in :employeeIds)
             and (:status is null or a.status = :status)
           order by a.attendanceDate desc, a.employeeId asc
           """)
    Page<Attendance> report(@Param("from") LocalDate from,
                            @Param("to") LocalDate to,
                            @Param("employeeIds") List<Long> employeeIds,
                            @Param("status") Attendance.Status status,
                            Pageable pageable);

    @Query("""
           select count(a) from Attendance a
           where a.deletedAt is null and a.employeeId = :employeeId
             and a.attendanceDate between :from and :to and a.status in :statuses
           """)
    long countByEmployeeAndStatuses(@Param("employeeId") Long employeeId,
                                    @Param("from") LocalDate from,
                                    @Param("to") LocalDate to,
                                    @Param("statuses") List<Attendance.Status> statuses);

    @Query("""
           select coalesce(sum(a.overtimeMinutes), 0) from Attendance a
           where a.deletedAt is null and a.employeeId = :employeeId
             and a.attendanceDate between :from and :to
           """)
    long sumOvertimeMinutes(@Param("employeeId") Long employeeId,
                            @Param("from") LocalDate from,
                            @Param("to") LocalDate to);

    /** Employees who never clocked in on a working day, for the absent job. */
    @Query("""
           select a.employeeId from Attendance a
           where a.deletedAt is null and a.attendanceDate = :date
           """)
    List<Long> findEmployeeIdsWithAttendance(@Param("date") LocalDate date);
}
