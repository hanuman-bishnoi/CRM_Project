package com.agency.crm.hr.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.hr.dto.HrDtos.AttendanceResponse;
import com.agency.crm.hr.dto.HrDtos.AttendanceSummary;
import com.agency.crm.hr.dto.HrDtos.BreakRequest;
import com.agency.crm.hr.dto.HrDtos.BreakResponse;
import com.agency.crm.hr.dto.HrDtos.ClockInRequest;
import com.agency.crm.hr.dto.HrDtos.ClockOutRequest;
import com.agency.crm.hr.dto.HrDtos.ManualAttendanceRequest;
import com.agency.crm.hr.entity.Attendance;
import com.agency.crm.hr.service.AttendanceService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/attendance")
@RequiredArgsConstructor
@Tag(name = "Attendance", description = "Clock in/out, breaks, calendar and reports")
public class AttendanceController {

    private final AttendanceService attendanceService;

    @PostMapping("/clock-in")
    @PreAuthorize("hasAuthority('ATTENDANCE_CLOCK')")
    @Operation(summary = "Clock in",
            description = "Rejects a second clock-in on the same day. Applies the branch IP rule "
                    + "and geofence when configured, and marks late from the shift's grace period.")
    public AttendanceResponse clockIn(@Valid @RequestBody ClockInRequest request) {
        return attendanceService.clockIn(request);
    }

    @PostMapping("/clock-out")
    @PreAuthorize("hasAuthority('ATTENDANCE_CLOCK')")
    @Operation(summary = "Clock out and compute work, break and overtime minutes")
    public AttendanceResponse clockOut(@Valid @RequestBody ClockOutRequest request) {
        return attendanceService.clockOut(request);
    }

    @PostMapping("/break/start")
    @PreAuthorize("hasAuthority('ATTENDANCE_CLOCK')")
    public BreakResponse startBreak(@RequestBody(required = false) BreakRequest request) {
        return attendanceService.startBreak(request == null ? new BreakRequest(null) : request);
    }

    @PostMapping("/break/end")
    @PreAuthorize("hasAuthority('ATTENDANCE_CLOCK')")
    public BreakResponse endBreak() {
        return attendanceService.endBreak();
    }

    @GetMapping("/today")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    @Operation(summary = "My attendance for today, for the clock-in widget")
    public ResponseEntity<AttendanceResponse> today() {
        return attendanceService.today()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    @Operation(summary = "My attendance calendar for a month")
    public List<AttendanceResponse> myCalendar(@RequestParam int year, @RequestParam int month) {
        return attendanceService.myCalendar(year, month);
    }

    @GetMapping("/employee/{employeeId}")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    public List<AttendanceResponse> calendar(@PathVariable Long employeeId,
                                             @RequestParam int year,
                                             @RequestParam int month) {
        return attendanceService.calendar(employeeId, year, month);
    }

    @GetMapping("/board")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    @Operation(summary = "Daily board: present, late, on leave and absent with counts")
    public Map<String, Object> board(@RequestParam(required = false) LocalDate date) {
        return attendanceService.teamBoard(date);
    }

    @GetMapping("/report")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    public PageResponse<AttendanceResponse> report(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(required = false) Attendance.Status status,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(attendanceService.report(from, to, employeeId, status, pageable));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('ATTENDANCE_VIEW')")
    public AttendanceSummary summary(@RequestParam LocalDate from, @RequestParam LocalDate to) {
        return attendanceService.summary(from, to);
    }

    @PostMapping("/manual")
    @PreAuthorize("hasAuthority('ATTENDANCE_APPROVE')")
    @Operation(summary = "HR correction for one employee and date (audited)")
    public AttendanceResponse manual(@Valid @RequestBody ManualAttendanceRequest request) {
        return attendanceService.upsertManual(request);
    }
}
