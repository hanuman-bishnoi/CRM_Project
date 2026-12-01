package com.agency.crm.hr.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.hr.dto.HrDtos.AttendanceResponse;
import com.agency.crm.hr.dto.HrDtos.AttendanceSummary;
import com.agency.crm.hr.dto.HrDtos.BreakRequest;
import com.agency.crm.hr.dto.HrDtos.BreakResponse;
import com.agency.crm.hr.dto.HrDtos.ClockInRequest;
import com.agency.crm.hr.dto.HrDtos.ClockOutRequest;
import com.agency.crm.hr.dto.HrDtos.ManualAttendanceRequest;
import com.agency.crm.hr.entity.Attendance;
import com.agency.crm.hr.entity.AttendanceBreak;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.entity.Shift;
import com.agency.crm.hr.repository.AttendanceBreakRepository;
import com.agency.crm.hr.repository.AttendanceRepository;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.hr.repository.HolidayRepository;
import com.agency.crm.hr.repository.LeaveRequestRepository;
import com.agency.crm.hr.repository.ShiftAssignmentRepository;
import com.agency.crm.hr.repository.ShiftRepository;
import com.agency.crm.organization.entity.Branch;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Clock in / out, breaks, late marking and attendance reports
 * (blueprint module 6).
 *
 * <p>Rules enforced here:
 * <ul>
 *   <li>one clock-in per employee per day (service check plus a unique index)</li>
 *   <li>clock-out needs an open clock-in</li>
 *   <li>late is computed from the employee's shift and its grace period</li>
 *   <li>optional IP restriction and geofence per branch</li>
 *   <li>half day when worked hours fall below the shift's half-day threshold</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class AttendanceService {

    private static final int EARTH_RADIUS_METRES = 6_371_000;

    private final AttendanceRepository attendanceRepository;
    private final AttendanceBreakRepository breakRepository;
    private final EmployeeRepository employeeRepository;
    private final ShiftRepository shiftRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final HolidayRepository holidayRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final BranchRepository branchRepository;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final SettingsService settingsService;
    private final AuditService auditService;

    // --------------------------------------------------------- clock in/out

    @Transactional
    public AttendanceResponse clockIn(ClockInRequest request) {
        Employee employee = currentEmployee();
        LocalDate today = LocalDate.now(zone());

        attendanceRepository.findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(employee.getId(), today)
                .ifPresent(existing -> {
                    if (existing.getClockInAt() != null) {
                        throw new BusinessRuleException("ALREADY_CLOCKED_IN",
                                "You have already clocked in today at "
                                        + existing.getClockInAt().atZone(zone()).toLocalTime()
                                            .withSecond(0).withNano(0));
                    }
                });

        String clientIp = clientIp();
        Shift shift = resolveShift(employee, today);
        Branch branch = employee.getBranchId() == null ? null
                : branchRepository.findByIdAndDeletedAtIsNull(employee.getBranchId()).orElse(null);

        enforceIpRestriction(branch, clientIp);
        enforceGeofence(branch, request.latitude(), request.longitude());
        enforceSelfieRequirement(request.selfieFileId());

        Instant now = Instant.now();
        Attendance attendance = attendanceRepository
                .findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(employee.getId(), today)
                .orElseGet(Attendance::new);

        attendance.setEmployeeId(employee.getId());
        attendance.setAttendanceDate(today);
        attendance.setShiftId(shift == null ? null : shift.getId());
        attendance.setClockInAt(now);
        attendance.setClockInLat(request.latitude());
        attendance.setClockInLng(request.longitude());
        attendance.setClockInIp(clientIp);
        attendance.setSelfieFileId(request.selfieFileId());
        attendance.setRemarks(request.remarks());
        attendance.setSource(Attendance.Source.WEB);

        applyLateMark(attendance, shift, now);
        attendance.setStatus(attendance.isLate() ? Attendance.Status.LATE : Attendance.Status.PRESENT);

        Attendance saved = attendanceRepository.save(attendance);
        auditService.record("Attendance", saved.getId(), AuditLog.Action.CREATE,
                "Clocked in" + (saved.isLate() ? " (late by " + saved.getLateMinutes() + " min)" : ""));
        return toResponse(saved);
    }

    @Transactional
    public AttendanceResponse clockOut(ClockOutRequest request) {
        Employee employee = currentEmployee();
        LocalDate today = LocalDate.now(zone());

        Attendance attendance = attendanceRepository
                .findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(employee.getId(), today)
                .orElseThrow(() -> new BusinessRuleException("NOT_CLOCKED_IN",
                        "You have not clocked in today"));

        if (attendance.getClockInAt() == null) {
            throw new BusinessRuleException("NOT_CLOCKED_IN", "You have not clocked in today");
        }
        if (attendance.getClockOutAt() != null) {
            throw new BusinessRuleException("ALREADY_CLOCKED_OUT",
                    "You already clocked out today at "
                            + attendance.getClockOutAt().atZone(zone()).toLocalTime()
                                .withSecond(0).withNano(0));
        }

        // Close any break left open, so work minutes are not overstated.
        breakRepository.findFirstByAttendanceIdAndEndedAtIsNullAndDeletedAtIsNull(attendance.getId())
                .ifPresent(openBreak -> {
                    openBreak.setEndedAt(Instant.now());
                    openBreak.setMinutes((int) Duration.between(
                            openBreak.getStartedAt(), openBreak.getEndedAt()).toMinutes());
                    breakRepository.save(openBreak);
                });

        Instant now = Instant.now();
        attendance.setClockOutAt(now);
        attendance.setClockOutLat(request.latitude());
        attendance.setClockOutLng(request.longitude());
        attendance.setClockOutIp(clientIp());
        if (request.remarks() != null && !request.remarks().isBlank()) {
            attendance.setRemarks(request.remarks());
        }

        recalculateMinutes(attendance);

        Attendance saved = attendanceRepository.save(attendance);
        auditService.record("Attendance", saved.getId(), AuditLog.Action.UPDATE,
                "Clocked out after " + saved.getWorkMinutes() + " minutes");
        return toResponse(saved);
    }

    @Transactional
    public BreakResponse startBreak(BreakRequest request) {
        Attendance attendance = requireOpenAttendance();
        breakRepository.findFirstByAttendanceIdAndEndedAtIsNullAndDeletedAtIsNull(attendance.getId())
                .ifPresent(openBreak -> {
                    throw new BusinessRuleException("BREAK_ALREADY_OPEN",
                            "A break is already running. End it before starting another.");
                });

        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setAttendanceId(attendance.getId());
        attendanceBreak.setBreakType(parseBreakType(request.breakType()));
        attendanceBreak.setStartedAt(Instant.now());
        AttendanceBreak saved = breakRepository.save(attendanceBreak);
        return toBreakResponse(saved);
    }

    @Transactional
    public BreakResponse endBreak() {
        Attendance attendance = requireOpenAttendance();
        AttendanceBreak attendanceBreak = breakRepository
                .findFirstByAttendanceIdAndEndedAtIsNullAndDeletedAtIsNull(attendance.getId())
                .orElseThrow(() -> new BusinessRuleException("NO_OPEN_BREAK", "No break is running"));

        attendanceBreak.setEndedAt(Instant.now());
        attendanceBreak.setMinutes((int) Duration.between(
                attendanceBreak.getStartedAt(), attendanceBreak.getEndedAt()).toMinutes());
        AttendanceBreak saved = breakRepository.save(attendanceBreak);

        attendance.setBreakMinutes(totalBreakMinutes(attendance.getId()));
        attendanceRepository.save(attendance);
        return toBreakResponse(saved);
    }

    // ----------------------------------------------------------- my records

    public Optional<AttendanceResponse> today() {
        Employee employee = currentEmployee();
        return attendanceRepository
                .findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(employee.getId(), LocalDate.now(zone()))
                .map(this::toResponse);
    }

    public List<AttendanceResponse> myCalendar(int year, int month) {
        Employee employee = currentEmployee();
        return calendar(employee.getId(), year, month);
    }

    public List<AttendanceResponse> calendar(Long employeeId, int year, int month) {
        Employee employee = requireEmployee(employeeId);
        assertCanSee(employee);

        LocalDate from = LocalDate.of(year, month, 1);
        LocalDate to = from.withDayOfMonth(from.lengthOfMonth());
        return attendanceRepository
                .findByEmployeeIdAndAttendanceDateBetweenAndDeletedAtIsNullOrderByAttendanceDateAsc(
                        employeeId, from, to)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    // ------------------------------------------------------- team and report

    /** Daily board: present, late, on leave and absent columns with counts. */
    public Map<String, Object> teamBoard(LocalDate date) {
        LocalDate day = date == null ? LocalDate.now(zone()) : date;
        List<Long> visibleEmployeeIds = visibleEmployeeIds();

        List<Attendance> rows = attendanceRepository.findByAttendanceDateAndDeletedAtIsNull(day).stream()
                .filter(row -> visibleEmployeeIds == null || visibleEmployeeIds.contains(row.getEmployeeId()))
                .toList();

        List<AttendanceResponse> present = rows.stream()
                .filter(row -> row.getStatus() == Attendance.Status.PRESENT)
                .map(this::toResponse).toList();
        List<AttendanceResponse> late = rows.stream()
                .filter(row -> row.getStatus() == Attendance.Status.LATE || row.isLate())
                .map(this::toResponse).toList();
        List<AttendanceResponse> onLeave = rows.stream()
                .filter(row -> row.getStatus() == Attendance.Status.LEAVE)
                .map(this::toResponse).toList();

        List<Long> withAttendance = rows.stream().map(Attendance::getEmployeeId).toList();
        List<Employee> absent = employeeRepository.findByStatusAndDeletedAtIsNull(Employee.Status.ACTIVE)
                .stream()
                .filter(employee -> visibleEmployeeIds == null
                        || visibleEmployeeIds.contains(employee.getId()))
                .filter(employee -> !withAttendance.contains(employee.getId()))
                .filter(employee -> !isNonWorkingDay(employee, day))
                .toList();

        Map<String, Object> board = new HashMap<>();
        board.put("date", day);
        board.put("counts", new AttendanceSummary(present.size(), absent.size(), rows.stream()
                .filter(row -> row.getStatus() == Attendance.Status.HALF_DAY).count(),
                onLeave.size(), late.size(),
                rows.stream().filter(row -> row.getStatus() == Attendance.Status.WEEK_OFF).count(),
                rows.stream().filter(row -> row.getStatus() == Attendance.Status.HOLIDAY).count()));
        board.put("present", present);
        board.put("late", late);
        board.put("onLeave", onLeave);
        board.put("absent", absent.stream()
                .map(employee -> Map.of("employeeId", employee.getId(),
                        "name", employee.fullName(),
                        "employeeCode", employee.getEmployeeCode()))
                .toList());
        return board;
    }

    public Page<AttendanceResponse> report(LocalDate from, LocalDate to, Long employeeId,
                                           Attendance.Status status, Pageable pageable) {
        LocalDate start = from == null ? LocalDate.now(zone()).withDayOfMonth(1) : from;
        LocalDate end = to == null ? LocalDate.now(zone()) : to;

        List<Long> employeeIds;
        if (employeeId != null) {
            assertCanSee(requireEmployee(employeeId));
            employeeIds = List.of(employeeId);
        } else {
            employeeIds = visibleEmployeeIds();
        }
        return attendanceRepository.report(start, end, employeeIds, status, pageable)
                .map(this::toResponse);
    }

    public AttendanceSummary summary(LocalDate from, LocalDate to) {
        Map<Attendance.Status, Long> counts = new HashMap<>();
        attendanceRepository.summaryBetween(from, to, visibleEmployeeIds())
                .forEach(row -> counts.put((Attendance.Status) row[0], ((Number) row[1]).longValue()));

        return new AttendanceSummary(
                counts.getOrDefault(Attendance.Status.PRESENT, 0L),
                counts.getOrDefault(Attendance.Status.ABSENT, 0L),
                counts.getOrDefault(Attendance.Status.HALF_DAY, 0L),
                counts.getOrDefault(Attendance.Status.LEAVE, 0L),
                counts.getOrDefault(Attendance.Status.LATE, 0L),
                counts.getOrDefault(Attendance.Status.WEEK_OFF, 0L),
                counts.getOrDefault(Attendance.Status.HOLIDAY, 0L));
    }

    /** HR correction with an audit trail. */
    @Transactional
    public AttendanceResponse upsertManual(ManualAttendanceRequest request) {
        Employee employee = requireEmployee(request.employeeId());

        Attendance attendance = attendanceRepository
                .findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(
                        employee.getId(), request.attendanceDate())
                .orElseGet(Attendance::new);

        boolean isNew = attendance.getId() == null;
        attendance.setEmployeeId(employee.getId());
        attendance.setAttendanceDate(request.attendanceDate());
        attendance.setClockInAt(request.clockInAt());
        attendance.setClockOutAt(request.clockOutAt());
        attendance.setStatus(parseStatus(request.status()));
        attendance.setRemarks(request.remarks());
        attendance.setSource(Attendance.Source.MANUAL);
        attendance.setApprovedBy(SecurityUtils.currentUserId());
        attendance.setApprovedAt(Instant.now());

        if (request.clockInAt() != null && request.clockOutAt() != null) {
            recalculateMinutes(attendance);
            attendance.setStatus(parseStatus(request.status()));
        }

        Attendance saved = attendanceRepository.save(attendance);
        auditService.record("Attendance", saved.getId(),
                isNew ? AuditLog.Action.CREATE : AuditLog.Action.UPDATE,
                "Manual attendance for employee " + employee.getEmployeeCode()
                        + " on " + request.attendanceDate() + ": " + saved.getStatus());
        return toResponse(saved);
    }

    /** Nightly job: mark absent anyone with no attendance row on a working day. */
    @Transactional
    public int markAbsentees(LocalDate date) {
        List<Long> withAttendance = attendanceRepository.findEmployeeIdsWithAttendance(date);
        List<Employee> active = employeeRepository.findByStatusAndDeletedAtIsNull(Employee.Status.ACTIVE);

        int marked = 0;
        for (Employee employee : active) {
            if (withAttendance.contains(employee.getId())) {
                continue;
            }
            Attendance attendance = new Attendance();
            attendance.setEmployeeId(employee.getId());
            attendance.setAttendanceDate(date);
            attendance.setSource(Attendance.Source.MANUAL);

            if (!holidayRepository.findForDate(date, employee.getBranchId()).isEmpty()) {
                attendance.setStatus(Attendance.Status.HOLIDAY);
            } else if (isWeekOff(employee, date)) {
                attendance.setStatus(Attendance.Status.WEEK_OFF);
            } else if (!leaveRequestRepository.findApprovedOn(employee.getId(), date).isEmpty()) {
                attendance.setStatus(Attendance.Status.LEAVE);
            } else {
                attendance.setStatus(Attendance.Status.ABSENT);
            }
            attendanceRepository.save(attendance);
            marked++;
        }
        log.info("Attendance backfill for {}: {} row(s) created", date, marked);
        return marked;
    }

    // ------------------------------------------------------------- helpers

    private void applyLateMark(Attendance attendance, Shift shift, Instant clockIn) {
        if (shift == null) {
            attendance.setLate(false);
            attendance.setLateMinutes(0);
            return;
        }
        LocalTime actual = clockIn.atZone(zone()).toLocalTime();
        LocalTime allowed = shift.getStartTime().plusMinutes(shift.getGraceMinutes());
        if (actual.isAfter(allowed)) {
            int lateMinutes = (int) Duration.between(shift.getStartTime(), actual).toMinutes();
            attendance.setLate(true);
            attendance.setLateMinutes(Math.max(0, lateMinutes));
        } else {
            attendance.setLate(false);
            attendance.setLateMinutes(0);
        }
    }

    private void recalculateMinutes(Attendance attendance) {
        if (attendance.getClockInAt() == null || attendance.getClockOutAt() == null) {
            return;
        }
        int breakMinutes = totalBreakMinutes(attendance.getId());
        long gross = Duration.between(attendance.getClockInAt(), attendance.getClockOutAt()).toMinutes();
        int work = (int) Math.max(0, gross - breakMinutes);

        attendance.setBreakMinutes(breakMinutes);
        attendance.setWorkMinutes(work);

        Shift shift = attendance.getShiftId() == null ? null
                : shiftRepository.findByIdAndDeletedAtIsNull(attendance.getShiftId()).orElse(null);
        if (shift == null) {
            return;
        }

        int fullDayMinutes = shift.getFullDayHours().multiply(BigDecimal.valueOf(60)).intValue();
        int halfDayMinutes = shift.getHalfDayHours().multiply(BigDecimal.valueOf(60)).intValue();

        if (work >= fullDayMinutes) {
            attendance.setOvertimeMinutes(work - fullDayMinutes);
            attendance.setStatus(attendance.isLate() ? Attendance.Status.LATE : Attendance.Status.PRESENT);
        } else if (work >= halfDayMinutes) {
            attendance.setOvertimeMinutes(0);
            attendance.setStatus(Attendance.Status.HALF_DAY);
        } else {
            attendance.setOvertimeMinutes(0);
            attendance.setStatus(Attendance.Status.HALF_DAY);
        }

        LocalTime actualOut = attendance.getClockOutAt().atZone(zone()).toLocalTime();
        if (actualOut.isBefore(shift.getEndTime())) {
            attendance.setEarlyOutMinutes(
                    (int) Duration.between(actualOut, shift.getEndTime()).toMinutes());
        }
    }

    private int totalBreakMinutes(Long attendanceId) {
        if (attendanceId == null) {
            return 0;
        }
        return breakRepository.findByAttendanceIdAndDeletedAtIsNullOrderByStartedAtAsc(attendanceId).stream()
                .mapToInt(AttendanceBreak::getMinutes)
                .sum();
    }

    private void enforceIpRestriction(Branch branch, String clientIp) {
        if (!settingsService.getBoolean("attendance.allow_ip_restriction", false)) {
            return;
        }
        if (branch == null || branch.getAllowedIps() == null || branch.getAllowedIps().isBlank()) {
            return;
        }
        boolean allowed = java.util.Arrays.stream(branch.getAllowedIps().split(","))
                .map(String::trim)
                .filter(entry -> !entry.isEmpty())
                .anyMatch(entry -> clientIp != null && clientIp.startsWith(entry));
        if (!allowed) {
            throw new BusinessRuleException("IP_NOT_ALLOWED",
                    "Clock-in is only allowed from the office network");
        }
    }

    private void enforceGeofence(Branch branch, BigDecimal latitude, BigDecimal longitude) {
        if (branch == null || branch.getLatitude() == null || branch.getLongitude() == null) {
            return;
        }
        Integer radius = branch.getGeofenceMeters() != null ? branch.getGeofenceMeters()
                : settingsService.getInt("attendance.geofence_meters", 0);
        if (radius == null || radius <= 0) {
            return;
        }
        if (latitude == null || longitude == null) {
            throw new BusinessRuleException("LOCATION_REQUIRED",
                    "Allow location access to clock in from this branch");
        }
        double distance = distanceMetres(branch.getLatitude().doubleValue(),
                branch.getLongitude().doubleValue(), latitude.doubleValue(), longitude.doubleValue());
        if (distance > radius) {
            throw new BusinessRuleException("OUTSIDE_ALLOWED_LOCATION",
                    "You are %.0f m from %s. Clock-in is allowed within %d m."
                            .formatted(distance, branch.getName(), radius));
        }
    }

    private void enforceSelfieRequirement(Long selfieFileId) {
        if (settingsService.getBoolean("attendance.require_selfie", false) && selfieFileId == null) {
            throw new BusinessRuleException("SELFIE_REQUIRED", "A selfie is required to clock in");
        }
    }

    private double distanceMetres(double lat1, double lon1, double lat2, double lon2) {
        double deltaLat = Math.toRadians(lat2 - lat1);
        double deltaLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(deltaLat / 2) * Math.sin(deltaLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(deltaLon / 2) * Math.sin(deltaLon / 2);
        return EARTH_RADIUS_METRES * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private Shift resolveShift(Employee employee, LocalDate date) {
        return shiftAssignmentRepository.findCurrent(employee.getId(), date)
                .flatMap(assignment -> shiftRepository.findByIdAndDeletedAtIsNull(assignment.getShiftId()))
                .or(shiftRepository::findFirstByActiveTrueAndDeletedAtIsNullOrderByStartTimeAsc)
                .orElse(null);
    }

    private boolean isWeekOff(Employee employee, LocalDate date) {
        Shift shift = resolveShift(employee, date);
        String weekOffs = shift == null
                ? settingsService.getString("work.week_offs", "SUNDAY")
                : shift.getWeekOffs();
        return java.util.Arrays.stream(weekOffs.split(","))
                .map(String::trim)
                .anyMatch(day -> day.equalsIgnoreCase(date.getDayOfWeek().name()));
    }

    private boolean isNonWorkingDay(Employee employee, LocalDate date) {
        return isWeekOff(employee, date)
                || !holidayRepository.findForDate(date, employee.getBranchId()).isEmpty();
    }

    private Attendance requireOpenAttendance() {
        Employee employee = currentEmployee();
        Attendance attendance = attendanceRepository
                .findByEmployeeIdAndAttendanceDateAndDeletedAtIsNull(employee.getId(), LocalDate.now(zone()))
                .orElseThrow(() -> new BusinessRuleException("NOT_CLOCKED_IN",
                        "Clock in before starting a break"));
        if (attendance.getClockOutAt() != null) {
            throw new BusinessRuleException("ALREADY_CLOCKED_OUT",
                    "You have already clocked out for today");
        }
        return attendance;
    }

    /** The employee record of the signed-in user. */
    public Employee currentEmployee() {
        Long userId = SecurityUtils.requireUserId();
        return employeeRepository.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessRuleException("NO_EMPLOYEE_RECORD",
                        "Your login is not linked to an employee record. Ask HR to link it."));
    }

    private Employee requireEmployee(Long employeeId) {
        return employeeRepository.findByIdAndDeletedAtIsNull(employeeId)
                .orElseThrow(() -> new NotFoundException("Employee", employeeId));
    }

    private void assertCanSee(Employee employee) {
        if (SecurityUtils.hasPermission("ATTENDANCE_APPROVE") || SecurityUtils.hasPermission("EMPLOYEE_VIEW")) {
            return;
        }
        if (employee.getUserId() != null && employee.getUserId().equals(SecurityUtils.currentUserId())) {
            return;
        }
        dataScopeResolver.assertCanAccessOwner(employee.getUserId());
    }

    /** Employee ids inside the caller's data scope, or null for everyone. */
    private List<Long> visibleEmployeeIds() {
        Optional<List<Long>> visibleUserIds = dataScopeResolver.visibleUserIds();
        if (visibleUserIds.isEmpty()) {
            return null;
        }
        List<Long> userIds = visibleUserIds.get();
        if (userIds.isEmpty()) {
            return List.of();
        }
        List<Long> employeeIds = new ArrayList<>();
        for (Long userId : userIds) {
            employeeRepository.findByUserIdAndDeletedAtIsNull(userId)
                    .ifPresent(employee -> employeeIds.add(employee.getId()));
        }
        return employeeIds;
    }

    private String clientIp() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return null;
        }
        var request = attributes.getRequest();
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private ZoneId zone() {
        return ZoneId.systemDefault();
    }

    private AttendanceResponse toResponse(Attendance attendance) {
        Employee employee = employeeRepository.findByIdAndDeletedAtIsNull(attendance.getEmployeeId())
                .orElse(null);
        Shift shift = attendance.getShiftId() == null ? null
                : shiftRepository.findByIdAndDeletedAtIsNull(attendance.getShiftId()).orElse(null);
        List<BreakResponse> breaks = attendance.getId() == null ? List.of()
                : breakRepository.findByAttendanceIdAndDeletedAtIsNullOrderByStartedAtAsc(attendance.getId())
                        .stream().map(this::toBreakResponse).toList();
        boolean onBreak = breaks.stream().anyMatch(item -> item.endedAt() == null);

        return new AttendanceResponse(attendance.getId(), attendance.getEmployeeId(),
                employee == null ? null : employee.fullName(), attendance.getAttendanceDate(),
                attendance.getShiftId(), shift == null ? null : shift.getName(),
                attendance.getClockInAt(), attendance.getClockOutAt(), attendance.getWorkMinutes(),
                attendance.getBreakMinutes(), attendance.getOvertimeMinutes(),
                attendance.getStatus().name(), attendance.isLate(), attendance.getLateMinutes(),
                attendance.getEarlyOutMinutes(), attendance.getSource().name(), attendance.getRemarks(),
                attendance.getSelfieFileId(), onBreak, breaks);
    }

    private BreakResponse toBreakResponse(AttendanceBreak attendanceBreak) {
        return new BreakResponse(attendanceBreak.getId(), attendanceBreak.getBreakType().name(),
                attendanceBreak.getStartedAt(), attendanceBreak.getEndedAt(), attendanceBreak.getMinutes());
    }

    private Attendance.Status parseStatus(String raw) {
        try {
            return Attendance.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STATUS",
                    "Status must be PRESENT, ABSENT, HALF_DAY, LEAVE, LATE, WEEK_OFF or HOLIDAY");
        }
    }

    private AttendanceBreak.BreakType parseBreakType(String raw) {
        if (raw == null || raw.isBlank()) {
            return AttendanceBreak.BreakType.SHORT;
        }
        try {
            return AttendanceBreak.BreakType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return AttendanceBreak.BreakType.SHORT;
        }
    }

    /** Worked days in a period, used by payroll. */
    public BigDecimal workedDays(Long employeeId, LocalDate from, LocalDate to) {
        long full = attendanceRepository.countByEmployeeAndStatuses(employeeId, from, to,
                List.of(Attendance.Status.PRESENT, Attendance.Status.LATE));
        long half = attendanceRepository.countByEmployeeAndStatuses(employeeId, from, to,
                List.of(Attendance.Status.HALF_DAY));
        return BigDecimal.valueOf(full)
                .add(BigDecimal.valueOf(half).multiply(BigDecimal.valueOf(0.5)))
                .setScale(1, RoundingMode.HALF_UP);
    }

    public BigDecimal overtimeHours(Long employeeId, LocalDate from, LocalDate to) {
        long minutes = attendanceRepository.sumOvertimeMinutes(employeeId, from, to);
        return BigDecimal.valueOf(minutes)
                .divide(BigDecimal.valueOf(60), 2, RoundingMode.HALF_UP);
    }

    /** Count of week-offs and holidays in a period, so payroll can derive working days. */
    public long nonWorkingDays(Long employeeId, LocalDate from, LocalDate to) {
        Employee employee = requireEmployee(employeeId);
        long count = 0;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            if (isNonWorkingDay(employee, date)) {
                count++;
            }
        }
        return count;
    }
}
