package com.agency.crm.hr.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.hr.dto.HrDtos.HolidayRequest;
import com.agency.crm.hr.dto.HrDtos.HolidayResponse;
import com.agency.crm.hr.dto.HrDtos.LeaveTypeRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveTypeResponse;
import com.agency.crm.hr.dto.HrDtos.ShiftAssignmentRequest;
import com.agency.crm.hr.dto.HrDtos.ShiftRequest;
import com.agency.crm.hr.dto.HrDtos.ShiftResponse;
import com.agency.crm.hr.service.HrSettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1/hr")
@RequiredArgsConstructor
@Tag(name = "HR settings", description = "Shifts, roster, leave types and holidays")
public class HrSettingsController {

    private final HrSettingsService settingsService;

    // -------------------------------------------------------------- shifts

    @GetMapping("/shifts")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    public List<ShiftResponse> listShifts(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listShifts(activeOnly);
    }

    @PostMapping("/shifts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SHIFT_CREATE')")
    public ShiftResponse createShift(@Valid @RequestBody ShiftRequest request) {
        return settingsService.createShift(request);
    }

    @PutMapping("/shifts/{id}")
    @PreAuthorize("hasAuthority('SHIFT_EDIT')")
    public ShiftResponse updateShift(@PathVariable Long id, @Valid @RequestBody ShiftRequest request) {
        return settingsService.updateShift(id, request);
    }

    @DeleteMapping("/shifts/{id}")
    @PreAuthorize("hasAuthority('SHIFT_DELETE')")
    public ActionResponse deleteShift(@PathVariable Long id) {
        settingsService.deleteShift(id);
        return ActionResponse.ok("Shift removed");
    }

    @PostMapping("/shift-assignments")
    @PreAuthorize("hasAuthority('SHIFT_EDIT')")
    @Operation(summary = "Assign a shift from a date; the previous assignment is closed automatically")
    public ActionResponse assignShift(@Valid @RequestBody ShiftAssignmentRequest request) {
        settingsService.assignShift(request);
        return ActionResponse.ok("Shift assigned");
    }

    @GetMapping("/shift-assignments/{employeeId}")
    @PreAuthorize("hasAuthority('SHIFT_VIEW')")
    public List<RosterItem> roster(@PathVariable Long employeeId) {
        return settingsService.rosterFor(employeeId).stream()
                .map(assignment -> new RosterItem(assignment.getId(), assignment.getShiftId(),
                        assignment.getEffectiveFrom(), assignment.getEffectiveTo()))
                .toList();
    }

    public record RosterItem(Long id, Long shiftId, LocalDate effectiveFrom, LocalDate effectiveTo) {
    }

    // --------------------------------------------------------- leave types

    @GetMapping("/leave-types")
    @PreAuthorize("hasAuthority('LEAVE_VIEW')")
    public List<LeaveTypeResponse> listLeaveTypes(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return settingsService.listLeaveTypes(activeOnly);
    }

    @PostMapping("/leave-types")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LEAVE_EDIT')")
    public LeaveTypeResponse createLeaveType(@Valid @RequestBody LeaveTypeRequest request) {
        return settingsService.createLeaveType(request);
    }

    @PutMapping("/leave-types/{id}")
    @PreAuthorize("hasAuthority('LEAVE_EDIT')")
    public LeaveTypeResponse updateLeaveType(@PathVariable Long id,
                                             @Valid @RequestBody LeaveTypeRequest request) {
        return settingsService.updateLeaveType(id, request);
    }

    @DeleteMapping("/leave-types/{id}")
    @PreAuthorize("hasAuthority('LEAVE_EDIT')")
    @Operation(summary = "Deactivate a leave type (balances and history keep referencing it)")
    public ActionResponse deleteLeaveType(@PathVariable Long id) {
        settingsService.deleteLeaveType(id);
        return ActionResponse.ok("Leave type deactivated");
    }

    // ------------------------------------------------------------ holidays

    @GetMapping("/holidays")
    @PreAuthorize("hasAuthority('HOLIDAY_VIEW')")
    public List<HolidayResponse> listHolidays(@RequestParam(required = false) Integer year,
                                              @RequestParam(required = false) Long branchId) {
        return settingsService.listHolidays(year == null ? LocalDate.now().getYear() : year, branchId);
    }

    @PostMapping("/holidays")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('HOLIDAY_CREATE')")
    public HolidayResponse createHoliday(@Valid @RequestBody HolidayRequest request) {
        return settingsService.createHoliday(request);
    }

    @DeleteMapping("/holidays/{id}")
    @PreAuthorize("hasAuthority('HOLIDAY_DELETE')")
    public ActionResponse deleteHoliday(@PathVariable Long id) {
        settingsService.deleteHoliday(id);
        return ActionResponse.ok("Holiday deleted");
    }
}
