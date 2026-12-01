package com.agency.crm.hr.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.hr.dto.HrDtos.ApplyLeaveRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveBalanceResponse;
import com.agency.crm.hr.dto.HrDtos.LeaveDecisionRequest;
import com.agency.crm.hr.dto.HrDtos.LeaveRequestResponse;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.entity.LeaveBalance;
import com.agency.crm.hr.entity.LeaveRequest;
import com.agency.crm.hr.entity.LeaveType;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.hr.repository.HolidayRepository;
import com.agency.crm.hr.repository.LeaveBalanceRepository;
import com.agency.crm.hr.repository.LeaveRequestRepository;
import com.agency.crm.hr.repository.LeaveTypeRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

/**
 * Leave application and approval (blueprint module 6).
 *
 * <p>Rules enforced here:
 * <ul>
 *   <li>a request beyond the available balance is rejected (unpaid types excepted)</li>
 *   <li>overlapping live requests for the same employee are rejected</li>
 *   <li>notice-period, half-day and max-consecutive-day rules per leave type</li>
 *   <li>the balance row is locked while applying or approving, so two requests
 *       cannot both consume the last day</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class LeaveService {

    private static final BigDecimal HALF = BigDecimal.valueOf(0.5);

    private final LeaveRequestRepository requestRepository;
    private final LeaveBalanceRepository balanceRepository;
    private final LeaveTypeRepository leaveTypeRepository;
    private final EmployeeRepository employeeRepository;
    private final HolidayRepository holidayRepository;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final NotificationService notificationService;
    private final AuditService auditService;

    // --------------------------------------------------------------- apply

    @Transactional
    public LeaveRequestResponse apply(ApplyLeaveRequest request) {
        Employee employee = request.employeeId() != null
                ? requireEmployee(request.employeeId())
                : currentEmployee();

        if (!employee.getUserId().equals(SecurityUtils.currentUserId())
                && !SecurityUtils.hasPermission("LEAVE_EDIT")) {
            throw new BusinessRuleException("NOT_ALLOWED", "You can only apply leave for yourself");
        }

        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.leaveTypeId())
                .orElseThrow(() -> new NotFoundException("Leave type", request.leaveTypeId()));
        if (!leaveType.isActive()) {
            throw new BusinessRuleException("LEAVE_TYPE_INACTIVE",
                    leaveType.getName() + " is not available any more");
        }
        if (request.toDate().isBefore(request.fromDate())) {
            throw new BusinessRuleException("INVALID_DATES", "The end date cannot be before the start date");
        }
        if (request.halfDay() && !request.fromDate().equals(request.toDate())) {
            throw new BusinessRuleException("HALF_DAY_RANGE", "A half day must be a single date");
        }
        if (request.halfDay() && !leaveType.isAllowHalfDay()) {
            throw new BusinessRuleException("HALF_DAY_NOT_ALLOWED",
                    leaveType.getName() + " cannot be taken as a half day");
        }
        if (leaveType.getApplicableGender() != null && employee.getGender() != null
                && !leaveType.getApplicableGender().name().equals(employee.getGender().name())) {
            throw new BusinessRuleException("LEAVE_TYPE_NOT_APPLICABLE",
                    leaveType.getName() + " does not apply to this employee");
        }
        if (leaveType.isRequiresDocument() && request.documentFileId() == null) {
            throw new BusinessRuleException("DOCUMENT_REQUIRED",
                    leaveType.getName() + " needs a supporting document");
        }

        long noticeDays = ChronoUnit.DAYS.between(LocalDate.now(), request.fromDate());
        if (leaveType.getMinNoticeDays() > 0 && noticeDays < leaveType.getMinNoticeDays()) {
            throw new BusinessRuleException("NOTICE_PERIOD",
                    leaveType.getName() + " needs " + leaveType.getMinNoticeDays()
                            + " day(s) notice");
        }

        BigDecimal days = countLeaveDays(employee, request.fromDate(), request.toDate(), request.halfDay());
        if (days.signum() <= 0) {
            throw new BusinessRuleException("NO_WORKING_DAYS",
                    "The selected dates are week-offs or holidays");
        }
        if (leaveType.getMaxConsecutiveDays() != null
                && days.compareTo(BigDecimal.valueOf(leaveType.getMaxConsecutiveDays())) > 0) {
            throw new BusinessRuleException("MAX_CONSECUTIVE",
                    leaveType.getName() + " allows at most "
                            + leaveType.getMaxConsecutiveDays() + " consecutive day(s)");
        }

        List<LeaveRequest> overlapping = requestRepository.findOverlapping(employee.getId(),
                request.fromDate(), request.toDate(),
                List.of(LeaveRequest.Status.PENDING, LeaveRequest.Status.APPROVED));
        if (!overlapping.isEmpty()) {
            LeaveRequest clash = overlapping.get(0);
            throw new BusinessRuleException("LEAVE_OVERLAP",
                    "You already have a " + clash.getStatus().name().toLowerCase()
                            + " leave from " + clash.getFromDate() + " to " + clash.getToDate());
        }

        int year = request.fromDate().getYear();
        if (leaveType.isPaid()) {
            LeaveBalance balance = lockBalance(employee.getId(), leaveType, year);
            if (balance.available().compareTo(days) < 0) {
                throw new BusinessRuleException("INSUFFICIENT_BALANCE",
                        "Only %s day(s) of %s left, but %s requested"
                                .formatted(balance.available().stripTrailingZeros().toPlainString(),
                                        leaveType.getName(), days.stripTrailingZeros().toPlainString()));
            }
            // Hold the days so a second request cannot use the same balance.
            balance.setPending(balance.getPending().add(days));
            balanceRepository.save(balance);
        }

        LeaveRequest leaveRequest = new LeaveRequest();
        leaveRequest.setEmployeeId(employee.getId());
        leaveRequest.setLeaveTypeId(leaveType.getId());
        leaveRequest.setFromDate(request.fromDate());
        leaveRequest.setToDate(request.toDate());
        leaveRequest.setHalfDay(request.halfDay());
        leaveRequest.setHalfDaySession(request.halfDay() && request.halfDaySession() != null
                ? LeaveRequest.HalfDaySession.valueOf(request.halfDaySession().toUpperCase())
                : null);
        leaveRequest.setDays(days);
        leaveRequest.setReason(request.reason().trim());
        leaveRequest.setContactDuringLeave(blankToNull(request.contactDuringLeave()));
        leaveRequest.setDocumentFileId(request.documentFileId());

        LeaveRequest saved = requestRepository.save(leaveRequest);

        notifyApprovers(employee, leaveType, saved);
        auditService.record("LeaveRequest", saved.getId(), AuditLog.Action.CREATE,
                "Applied for %s day(s) of %s from %s".formatted(days, leaveType.getName(),
                        request.fromDate()));
        return toResponse(saved);
    }

    private void notifyApprovers(Employee employee, LeaveType leaveType, LeaveRequest request) {
        List<Long> approverUserIds = new java.util.ArrayList<>();
        if (employee.getReportingTo() != null) {
            employeeRepository.findByIdAndDeletedAtIsNull(employee.getReportingTo())
                    .map(Employee::getUserId)
                    .ifPresent(approverUserIds::add);
        }
        userRepository.findActiveByRoleCodes(List.of("HR", "ADMIN")).stream()
                .map(User::getId)
                .forEach(approverUserIds::add);

        approverUserIds.stream().distinct().forEach(userId ->
                notificationService.notify(userId, Notification.Type.LEAVE_APPLIED,
                        employee.fullName() + " applied for leave",
                        "%s, %s to %s".formatted(leaveType.getName(),
                                request.getFromDate(), request.getToDate()),
                        "LEAVE_REQUEST", request.getId(), "/leaves/approvals"));
    }

    // -------------------------------------------------------------- decide

    @Transactional
    public LeaveRequestResponse approve(Long id, LeaveDecisionRequest decision) {
        LeaveRequest request = requireRequest(id);
        assertCanDecide(request);

        if (request.getStatus() != LeaveRequest.Status.PENDING) {
            throw new BusinessRuleException("ALREADY_DECIDED",
                    "This request is already " + request.getStatus().name().toLowerCase());
        }

        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.getLeaveTypeId())
                .orElseThrow(() -> new NotFoundException("Leave type", request.getLeaveTypeId()));

        if (leaveType.isPaid()) {
            LeaveBalance balance = lockBalance(request.getEmployeeId(), leaveType,
                    request.getFromDate().getYear());
            // Move the held days from pending into used.
            BigDecimal pending = balance.getPending().subtract(request.getDays());
            balance.setPending(pending.signum() < 0 ? BigDecimal.ZERO : pending);
            balance.setUsed(balance.getUsed().add(request.getDays()));
            balanceRepository.save(balance);
        }

        request.setStatus(LeaveRequest.Status.APPROVED);
        request.setApproverId(SecurityUtils.currentUserId());
        request.setDecidedAt(Instant.now());
        request.setDecisionComment(decision == null ? null : decision.comment());
        LeaveRequest saved = requestRepository.save(request);

        notifyEmployee(saved, Notification.Type.LEAVE_APPROVED, "Leave approved");
        auditService.record("LeaveRequest", id, AuditLog.Action.APPROVE,
                "Approved %s day(s) from %s".formatted(request.getDays(), request.getFromDate()));
        return toResponse(saved);
    }

    @Transactional
    public LeaveRequestResponse reject(Long id, LeaveDecisionRequest decision) {
        LeaveRequest request = requireRequest(id);
        assertCanDecide(request);

        if (request.getStatus() != LeaveRequest.Status.PENDING) {
            throw new BusinessRuleException("ALREADY_DECIDED",
                    "This request is already " + request.getStatus().name().toLowerCase());
        }
        if (decision == null || decision.comment() == null || decision.comment().isBlank()) {
            throw new BusinessRuleException("REASON_REQUIRED", "Add a comment when rejecting leave");
        }

        releaseHold(request);

        request.setStatus(LeaveRequest.Status.REJECTED);
        request.setApproverId(SecurityUtils.currentUserId());
        request.setDecidedAt(Instant.now());
        request.setDecisionComment(decision.comment());
        LeaveRequest saved = requestRepository.save(request);

        notifyEmployee(saved, Notification.Type.LEAVE_REJECTED, "Leave rejected");
        auditService.record("LeaveRequest", id, AuditLog.Action.REJECT, decision.comment());
        return toResponse(saved);
    }

    @Transactional
    public LeaveRequestResponse withdraw(Long id) {
        LeaveRequest request = requireRequest(id);
        Employee employee = requireEmployee(request.getEmployeeId());

        if (!SecurityUtils.currentUserId().equals(employee.getUserId())) {
            throw new BusinessRuleException("NOT_YOUR_REQUEST", "You can only withdraw your own leave");
        }
        if (request.getStatus() == LeaveRequest.Status.PENDING) {
            releaseHold(request);
            request.setStatus(LeaveRequest.Status.WITHDRAWN);
        } else if (request.getStatus() == LeaveRequest.Status.APPROVED) {
            if (request.getFromDate().isBefore(LocalDate.now())) {
                throw new BusinessRuleException("LEAVE_STARTED",
                        "This leave has already started. Ask HR to cancel it.");
            }
            returnUsedDays(request);
            request.setStatus(LeaveRequest.Status.CANCELLED);
        } else {
            throw new BusinessRuleException("CANNOT_WITHDRAW",
                    "A " + request.getStatus().name().toLowerCase() + " request cannot be withdrawn");
        }

        LeaveRequest saved = requestRepository.save(request);
        auditService.record("LeaveRequest", id, AuditLog.Action.CANCEL, "Withdrawn by employee");
        return toResponse(saved);
    }

    /** HR cancelling an approved leave, which returns the days to the balance. */
    @Transactional
    public LeaveRequestResponse cancelAsHr(Long id, String reason) {
        LeaveRequest request = requireRequest(id);
        if (request.getStatus() == LeaveRequest.Status.APPROVED) {
            returnUsedDays(request);
        } else if (request.getStatus() == LeaveRequest.Status.PENDING) {
            releaseHold(request);
        }
        request.setStatus(LeaveRequest.Status.CANCELLED);
        request.setDecisionComment(reason);
        request.setApproverId(SecurityUtils.currentUserId());
        request.setDecidedAt(Instant.now());
        LeaveRequest saved = requestRepository.save(request);
        auditService.record("LeaveRequest", id, AuditLog.Action.CANCEL, reason);
        return toResponse(saved);
    }

    private void releaseHold(LeaveRequest request) {
        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.getLeaveTypeId())
                .orElse(null);
        if (leaveType == null || !leaveType.isPaid()) {
            return;
        }
        balanceRepository.findForUpdate(request.getEmployeeId(), leaveType.getId(),
                        request.getFromDate().getYear())
                .ifPresent(balance -> {
                    BigDecimal pending = balance.getPending().subtract(request.getDays());
                    balance.setPending(pending.signum() < 0 ? BigDecimal.ZERO : pending);
                    balanceRepository.save(balance);
                });
    }

    private void returnUsedDays(LeaveRequest request) {
        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.getLeaveTypeId())
                .orElse(null);
        if (leaveType == null || !leaveType.isPaid()) {
            return;
        }
        balanceRepository.findForUpdate(request.getEmployeeId(), leaveType.getId(),
                        request.getFromDate().getYear())
                .ifPresent(balance -> {
                    BigDecimal used = balance.getUsed().subtract(request.getDays());
                    balance.setUsed(used.signum() < 0 ? BigDecimal.ZERO : used);
                    balanceRepository.save(balance);
                });
    }

    // ------------------------------------------------------------- queries

    public Page<LeaveRequestResponse> myRequests(Pageable pageable) {
        Employee employee = currentEmployee();
        return requestRepository
                .findByEmployeeIdAndDeletedAtIsNullOrderByFromDateDesc(employee.getId(), pageable)
                .map(this::toResponse);
    }

    public Page<LeaveRequestResponse> approvalQueue(Pageable pageable) {
        return requestRepository
                .findByStatusAndDeletedAtIsNullOrderByFromDateAsc(LeaveRequest.Status.PENDING, pageable)
                .map(this::toResponse);
    }

    public Page<LeaveRequestResponse> search(LocalDate from, LocalDate to,
                                             LeaveRequest.Status status, Pageable pageable) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? start.plusMonths(1) : to;
        return requestRepository.search(null, status, start, end, pageable).map(this::toResponse);
    }

    public List<LeaveBalanceResponse> myBalances(Integer year) {
        Employee employee = currentEmployee();
        return balances(employee.getId(), year);
    }

    public List<LeaveBalanceResponse> balances(Long employeeId, Integer year) {
        Employee employee = requireEmployee(employeeId);
        int targetYear = year == null ? LocalDate.now().getYear() : year;

        return leaveTypeRepository.findByActiveTrueAndDeletedAtIsNullOrderByNameAsc().stream()
                .map(leaveType -> {
                    LeaveBalance balance = balanceRepository
                            .findByEmployeeIdAndLeaveTypeIdAndYearAndDeletedAtIsNull(
                                    employee.getId(), leaveType.getId(), targetYear)
                            .orElseGet(() -> seedBalance(employee.getId(), leaveType, targetYear));
                    return new LeaveBalanceResponse(leaveType.getId(), leaveType.getName(),
                            leaveType.getCode(), targetYear, balance.getOpening(), balance.getAccrued(),
                            balance.getCarriedForward(), balance.getUsed(), balance.getPending(),
                            balance.available(), leaveType.isPaid());
                })
                .toList();
    }

    public long pendingApprovalCount() {
        return requestRepository.countByStatusAndDeletedAtIsNull(LeaveRequest.Status.PENDING);
    }

    /** Opens the year's balance rows with the type's quota. */
    @Transactional
    public LeaveBalance seedBalance(Long employeeId, LeaveType leaveType, int year) {
        LeaveBalance balance = new LeaveBalance();
        balance.setEmployeeId(employeeId);
        balance.setLeaveTypeId(leaveType.getId());
        balance.setYear(year);
        balance.setOpening(leaveType.getAnnualQuota());
        return balanceRepository.save(balance);
    }

    // ------------------------------------------------------------- helpers

    /** Working days between two dates, skipping week-offs and holidays. */
    private BigDecimal countLeaveDays(Employee employee, LocalDate from, LocalDate to, boolean halfDay) {
        if (halfDay) {
            return HALF;
        }
        BigDecimal days = BigDecimal.ZERO;
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            boolean holiday = !holidayRepository.findForDate(date, employee.getBranchId()).isEmpty();
            boolean weekend = date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY;
            if (!holiday && !weekend) {
                days = days.add(BigDecimal.ONE);
            }
        }
        return days.setScale(1, RoundingMode.HALF_UP);
    }

    private LeaveBalance lockBalance(Long employeeId, LeaveType leaveType, int year) {
        return balanceRepository.findForUpdate(employeeId, leaveType.getId(), year)
                .orElseGet(() -> seedBalance(employeeId, leaveType, year));
    }

    private void assertCanDecide(LeaveRequest request) {
        if (SecurityUtils.hasPermission("LEAVE_APPROVE")) {
            Employee employee = requireEmployee(request.getEmployeeId());
            if (employee.getUserId() != null
                    && employee.getUserId().equals(SecurityUtils.currentUserId())) {
                throw new BusinessRuleException("SELF_APPROVAL", "You cannot approve your own leave");
            }
            return;
        }
        throw new BusinessRuleException("NOT_ALLOWED", "You do not have permission to decide leave requests");
    }

    private void notifyEmployee(LeaveRequest request, Notification.Type type, String title) {
        Employee employee = requireEmployee(request.getEmployeeId());
        if (employee.getUserId() == null) {
            return;
        }
        notificationService.notify(employee.getUserId(), type, title,
                "%s to %s%s".formatted(request.getFromDate(), request.getToDate(),
                        request.getDecisionComment() == null ? ""
                                : " - " + request.getDecisionComment()),
                "LEAVE_REQUEST", request.getId(), "/leaves/" + request.getId());
    }

    private LeaveRequest requireRequest(Long id) {
        return requestRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Leave request", id));
    }

    private Employee requireEmployee(Long id) {
        return employeeRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Employee", id));
    }

    private Employee currentEmployee() {
        Long userId = SecurityUtils.requireUserId();
        return employeeRepository.findByUserIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new BusinessRuleException("NO_EMPLOYEE_RECORD",
                        "Your login is not linked to an employee record. Ask HR to link it."));
    }

    private LeaveRequestResponse toResponse(LeaveRequest request) {
        Employee employee = employeeRepository.findByIdAndDeletedAtIsNull(request.getEmployeeId())
                .orElse(null);
        LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.getLeaveTypeId())
                .orElse(null);
        String approverName = request.getApproverId() == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(request.getApproverId())
                        .map(User::getName).orElse(null);

        return new LeaveRequestResponse(request.getId(), request.getEmployeeId(),
                employee == null ? null : employee.fullName(), request.getLeaveTypeId(),
                leaveType == null ? null : leaveType.getName(), request.getFromDate(), request.getToDate(),
                request.isHalfDay(),
                request.getHalfDaySession() == null ? null : request.getHalfDaySession().name(),
                request.getDays(), request.getReason(), request.getStatus().name(),
                request.getApproverId(), approverName, request.getDecidedAt(),
                request.getDecisionComment(), request.getAppliedAt(), request.getDocumentFileId());
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).filter(text -> !text.isBlank()).orElse(null);
    }

    /** Paid and unpaid leave days inside a period, used by payroll. */
    public BigDecimal[] leaveDaysForPayroll(Long employeeId, LocalDate from, LocalDate to) {
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal unpaid = BigDecimal.ZERO;

        for (LeaveRequest request : requestRepository.findApprovedBetween(employeeId, from, to)) {
            LeaveType leaveType = leaveTypeRepository.findByIdAndDeletedAtIsNull(request.getLeaveTypeId())
                    .orElse(null);
            BigDecimal daysInPeriod = overlapDays(request, from, to);
            if (leaveType != null && leaveType.isPaid()) {
                paid = paid.add(daysInPeriod);
            } else {
                unpaid = unpaid.add(daysInPeriod);
            }
        }
        return new BigDecimal[]{paid.setScale(1, RoundingMode.HALF_UP),
                unpaid.setScale(1, RoundingMode.HALF_UP)};
    }

    private BigDecimal overlapDays(LeaveRequest request, LocalDate from, LocalDate to) {
        LocalDate start = request.getFromDate().isBefore(from) ? from : request.getFromDate();
        LocalDate end = request.getToDate().isAfter(to) ? to : request.getToDate();
        if (end.isBefore(start)) {
            return BigDecimal.ZERO;
        }
        if (request.isHalfDay()) {
            return HALF;
        }
        return BigDecimal.valueOf(ChronoUnit.DAYS.between(start, end) + 1);
    }
}
