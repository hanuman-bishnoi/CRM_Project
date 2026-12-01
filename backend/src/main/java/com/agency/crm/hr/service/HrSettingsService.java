package com.agency.crm.hr.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.hr.dto.HrDtos.HolidayRequest;
import com.agency.crm.hr.dto.HrDtos.HolidayResponse;
import com.agency.crm.hr.dto.HrDtos.LeaveTypeRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveTypeResponse;
import com.agency.crm.hr.dto.HrDtos.ShiftAssignmentRequest;
import com.agency.crm.hr.dto.HrDtos.ShiftRequest;
import com.agency.crm.hr.dto.HrDtos.ShiftResponse;
import com.agency.crm.hr.entity.Holiday;
import com.agency.crm.hr.entity.LeaveType;
import com.agency.crm.hr.entity.Shift;
import com.agency.crm.hr.entity.ShiftAssignment;
import com.agency.crm.hr.repository.HolidayRepository;
import com.agency.crm.hr.repository.LeaveTypeRepository;
import com.agency.crm.hr.repository.ShiftAssignmentRepository;
import com.agency.crm.hr.repository.ShiftRepository;
import com.agency.crm.organization.entity.Branch;
import com.agency.crm.organization.repository.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Shifts, shift rosters, leave types and the holiday calendar. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class HrSettingsService {

    private final ShiftRepository shiftRepository;
    private final ShiftAssignmentRepository shiftAssignmentRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final HolidayRepository holidayRepository;
    private final BranchRepository branchRepository;

    // -------------------------------------------------------------- shifts

    public List<ShiftResponse> listShifts(boolean activeOnly) {
        List<Shift> shifts = activeOnly
                ? shiftRepository.findByActiveTrueAndDeletedAtIsNullOrderByStartTimeAsc()
                : shiftRepository.findByDeletedAtIsNullOrderByStartTimeAsc();
        return shifts.stream().map(this::toShiftResponse).toList();
    }

    @Transactional
    public ShiftResponse createShift(ShiftRequest request) {
        if (shiftRepository.existsByNameIgnoreCaseAndDeletedAtIsNull(request.name().trim())) {
            throw new DuplicateException("A shift named " + request.name() + " already exists");
        }
        Shift shift = new Shift();
        applyShift(shift, request);
        return toShiftResponse(shiftRepository.save(shift));
    }

    @Transactional
    public ShiftResponse updateShift(Long id, ShiftRequest request) {
        Shift shift = shiftRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Shift", id));
        applyShift(shift, request);
        return toShiftResponse(shiftRepository.save(shift));
    }

    @Transactional
    public void deleteShift(Long id) {
        Shift shift = shiftRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Shift", id));
        long assigned = shiftAssignmentRepository.countByShiftIdAndDeletedAtIsNull(id);
        if (assigned > 0) {
            shift.setActive(false);
            shiftRepository.save(shift);
            return;
        }
        shift.softDelete();
        shiftRepository.save(shift);
    }

    @Transactional
    public void assignShift(ShiftAssignmentRequest request) {
        shiftRepository.findByIdAndDeletedAtIsNull(request.shiftId())
                .orElseThrow(() -> new NotFoundException("Shift", request.shiftId()));
        if (request.effectiveTo() != null && request.effectiveTo().isBefore(request.effectiveFrom())) {
            throw new BusinessRuleException("INVALID_DATES", "End date cannot be before the start date");
        }

        // Close the previous open assignment so an employee has one shift per day.
        shiftAssignmentRepository.findCurrent(request.employeeId(), request.effectiveFrom())
                .ifPresent(previous -> {
                    if (previous.getEffectiveTo() == null) {
                        previous.setEffectiveTo(request.effectiveFrom().minusDays(1));
                        shiftAssignmentRepository.save(previous);
                    }
                });

        ShiftAssignment assignment = new ShiftAssignment();
        assignment.setEmployeeId(request.employeeId());
        assignment.setShiftId(request.shiftId());
        assignment.setEffectiveFrom(request.effectiveFrom());
        assignment.setEffectiveTo(request.effectiveTo());
        shiftAssignmentRepository.save(assignment);
    }

    public List<ShiftAssignment> rosterFor(Long employeeId) {
        return shiftAssignmentRepository
                .findByEmployeeIdAndDeletedAtIsNullOrderByEffectiveFromDesc(employeeId);
    }

    private void applyShift(Shift shift, ShiftRequest request) {
        if (!request.nightShift() && !request.endTime().isAfter(request.startTime())) {
            throw new BusinessRuleException("INVALID_SHIFT_TIMES",
                    "End time must be after start time, or mark this as a night shift");
        }
        shift.setName(request.name().trim());
        shift.setStartTime(request.startTime());
        shift.setEndTime(request.endTime());
        shift.setGraceMinutes(request.graceMinutes());
        shift.setHalfDayHours(request.halfDayHours() == null
                ? BigDecimal.valueOf(4) : request.halfDayHours());
        shift.setFullDayHours(request.fullDayHours() == null
                ? BigDecimal.valueOf(8) : request.fullDayHours());
        shift.setBreakMinutes(request.breakMinutes());
        shift.setNightShift(request.nightShift());
        shift.setWeekOffs(request.weekOffs().trim().toUpperCase());
        shift.setActive(request.active());
    }

    private ShiftResponse toShiftResponse(Shift shift) {
        return new ShiftResponse(shift.getId(), shift.getName(), shift.getStartTime(), shift.getEndTime(),
                shift.getGraceMinutes(), shift.getHalfDayHours(), shift.getFullDayHours(),
                shift.getBreakMinutes(), shift.isNightShift(), shift.getWeekOffs(), shift.isActive(),
                shiftAssignmentRepository.countByShiftIdAndDeletedAtIsNull(shift.getId()));
    }

    // --------------------------------------------------------- leave types

    public List<LeaveTypeResponse> listLeaveTypes(boolean activeOnly) {
        List<LeaveType> types = activeOnly
                ? leaveTypeRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc()
                : leaveTypeRepository.findByDeletedAtIsNullOrderByNameAsc();
        return types.stream().map(this::toLeaveTypeResponse).toList();
    }

    @Transactional
    public LeaveTypeResponse createLeaveType(LeaveTypeRequest request) {
        String code = request.code().trim().toUpperCase();
        if (leaveTypeRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A leave type with code " + code + " already exists");
        }
        LeaveType leaveType = new LeaveType();
        leaveType.setCode(code);
        applyLeaveType(leaveType, request);
        return toLeaveTypeResponse(leaveTypeRepository.save(leaveType));
    }

    @Transactional
    public LeaveTypeResponse updateLeaveType(Long id, LeaveTypeRequest request) {
        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Leave type", id));
        applyLeaveType(leaveType, request);
        return toLeaveTypeResponse(leaveTypeRepository.save(leaveType));
    }

    @Transactional
    public void deleteLeaveType(Long id) {
        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Leave type", id));
        // Balances and history reference it, so deactivate rather than delete.
        leaveType.setActive(false);
        leaveTypeRepository.save(leaveType);
    }

    private void applyLeaveType(LeaveType leaveType, LeaveTypeRequest request) {
        leaveType.setName(request.name().trim());
        leaveType.setAnnualQuota(request.annualQuota() == null ? BigDecimal.ZERO : request.annualQuota());
        leaveType.setPaid(request.paid());
        leaveType.setCarryForward(request.carryForward());
        leaveType.setMaxCarryForward(request.maxCarryForward() == null
                ? BigDecimal.ZERO : request.maxCarryForward());
        leaveType.setAllowHalfDay(request.allowHalfDay());
        leaveType.setRequiresDocument(request.requiresDocument());
        leaveType.setMinNoticeDays(request.minNoticeDays());
        leaveType.setMaxConsecutiveDays(request.maxConsecutiveDays());
        leaveType.setApplicableGender(request.applicableGender() == null
                || request.applicableGender().isBlank()
                ? null
                : LeaveType.Gender.valueOf(request.applicableGender().trim().toUpperCase()));
        leaveType.setActive(request.active());
    }

    private LeaveTypeResponse toLeaveTypeResponse(LeaveType leaveType) {
        return new LeaveTypeResponse(leaveType.getId(), leaveType.getName(), leaveType.getCode(),
                leaveType.getAnnualQuota(), leaveType.isPaid(), leaveType.isCarryForward(),
                leaveType.getMaxCarryForward(), leaveType.isAllowHalfDay(),
                leaveType.isRequiresDocument(), leaveType.getMinNoticeDays(),
                leaveType.getMaxConsecutiveDays(),
                leaveType.getApplicableGender() == null ? null : leaveType.getApplicableGender().name(),
                leaveType.isActive());
    }

    // ------------------------------------------------------------ holidays

    public List<HolidayResponse> listHolidays(int year, Long branchId) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        List<Holiday> holidays = branchId == null
                ? holidayRepository.findByHolidayDateBetweenAndDeletedAtIsNullOrderByHolidayDateAsc(from, to)
                : holidayRepository.findForRange(from, to, branchId);
        return holidays.stream().map(this::toHolidayResponse).toList();
    }

    @Transactional
    public HolidayResponse createHoliday(HolidayRequest request) {
        if (holidayRepository.existsByHolidayDateAndBranchIdAndDeletedAtIsNull(
                request.holidayDate(), request.branchId())) {
            throw new DuplicateException("A holiday is already set for " + request.holidayDate());
        }
        Holiday holiday = new Holiday();
        holiday.setName(request.name().trim());
        holiday.setHolidayDate(request.holidayDate());
        holiday.setBranchId(request.branchId());
        holiday.setOptional(request.optional());
        holiday.setDescription(request.description());
        return toHolidayResponse(holidayRepository.save(holiday));
    }

    @Transactional
    public void deleteHoliday(Long id) {
        Holiday holiday = holidayRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Holiday", id));
        holiday.softDelete();
        holidayRepository.save(holiday);
    }

    private HolidayResponse toHolidayResponse(Holiday holiday) {
        String branchName = holiday.getBranchId() == null ? null
                : branchRepository.findByIdAndDeletedAtIsNull(holiday.getBranchId())
                        .map(Branch::getName).orElse(null);
        return new HolidayResponse(holiday.getId(), holiday.getName(), holiday.getHolidayDate(),
                holiday.getBranchId(), branchName, holiday.isOptional(), holiday.getDescription(),
                holiday.getHolidayDate().getDayOfWeek().name());
    }
}
