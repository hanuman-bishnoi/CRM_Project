package com.agency.crm.hr.repository;

import com.agency.crm.hr.entity.AttendanceBreak;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface AttendanceBreakRepository extends JpaRepository<AttendanceBreak, Long> {

    List<AttendanceBreak> findByAttendanceIdAndDeletedAtIsNullOrderByStartedAtAsc(Long attendanceId);

    Optional<AttendanceBreak> findFirstByAttendanceIdAndEndedAtIsNullAndDeletedAtIsNull(Long attendanceId);

    long countByAttendanceIdAndDeletedAtIsNull(Long attendanceId);
}
