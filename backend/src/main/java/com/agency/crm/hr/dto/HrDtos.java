package com.agency.crm.hr.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

public final class HrDtos {

    private HrDtos() {
    }

    private static final String PHONE = "^[6-9]\\d{9}$";

    // ------------------------------------------------------------ employee

    public record EmployeeRequest(
            Long userId,
            @Size(max = 40) String employeeCode,
            @NotBlank @Size(max = 80) String firstName,
            @Size(max = 80) String lastName,
            LocalDate dateOfBirth,
            String gender,
            @Email @Size(max = 150) String personalEmail,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String personalPhone,
            @Size(max = 120) String emergencyContactName,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String emergencyContactPhone,
            @Size(max = 5) String bloodGroup,
            @Size(max = 20) String maritalStatus,
            @Size(max = 300) String currentAddress,
            @Size(max = 300) String permanentAddress,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{6}$|^$", message = "PIN code must be 6 digits") String pincode,
            @Pattern(regexp = "^[A-Z]{5}\\d{4}[A-Z]$|^$", message = "Invalid PAN") String pan,
            @Pattern(regexp = "^\\d{12}$|^$", message = "Aadhaar must be 12 digits") String aadhaar,
            @Size(max = 30) String bankAccountNumber,
            @Pattern(regexp = "^[A-Z]{4}0[A-Z0-9]{6}$|^$", message = "Invalid IFSC") String bankIfsc,
            @Size(max = 120) String bankName,
            @Size(max = 30) String uanNumber,
            @Size(max = 30) String esicNumber,
            Long branchId,
            Long departmentId,
            Long designationId,
            Long reportingTo,
            @NotBlank String employmentType,
            @NotNull LocalDate joinedOn,
            LocalDate probationTill
    ) {
    }

    public record EmployeeResponse(
            Long id, Long userId, String employeeCode, String firstName, String lastName, String fullName,
            LocalDate dateOfBirth, String gender, String personalEmail, String personalPhone,
            String bloodGroup, String city, String state,
            /** Masked, never the raw value. */
            String panMasked, String aadhaarMasked, String bankAccountMasked, String bankName,
            Long branchId, String branchName, Long departmentId, String departmentName,
            Long designationId, String designationName, Long reportingTo, String reportingToName,
            String employmentType, LocalDate joinedOn, LocalDate probationTill, LocalDate confirmedOn,
            LocalDate exitDate, String status, Long photoFileId, int yearsOfService
    ) {
    }

    public record ExitEmployeeRequest(
            @NotNull LocalDate exitDate,
            @NotBlank @Size(max = 300) String reason,
            boolean deactivateUser
    ) {
    }

    public record EmployeeDocumentRequest(
            @NotBlank String docType,
            @Size(max = 80) String docNumber,
            LocalDate issuedOn,
            LocalDate expiresOn,
            @Size(max = 300) String notes
    ) {
    }

    public record EmployeeDocumentResponse(
            Long id, String docType, String docNumber, Long fileId, LocalDate issuedOn,
            LocalDate expiresOn, boolean verified, String verifiedByName, String notes, boolean expiringSoon
    ) {
    }

    // ---------------------------------------------------------- attendance

    public record ClockInRequest(
            BigDecimal latitude,
            BigDecimal longitude,
            @Size(max = 300) String address,
            Long selfieFileId,
            @Size(max = 300) String remarks
    ) {
    }

    public record ClockOutRequest(
            BigDecimal latitude,
            BigDecimal longitude,
            @Size(max = 300) String remarks
    ) {
    }

    public record BreakRequest(String breakType) {
    }

    public record AttendanceResponse(
            Long id, Long employeeId, String employeeName, LocalDate attendanceDate,
            Long shiftId, String shiftName, Instant clockInAt, Instant clockOutAt,
            int workMinutes, int breakMinutes, int overtimeMinutes, String status,
            boolean late, int lateMinutes, int earlyOutMinutes, String source,
            String remarks, Long selfieFileId, boolean onBreak, List<BreakResponse> breaks
    ) {
    }

    public record BreakResponse(Long id, String breakType, Instant startedAt, Instant endedAt, int minutes) {
    }

    public record AttendanceSummary(
            long present, long absent, long halfDay, long onLeave, long late, long weekOff, long holiday
    ) {
    }

    public record TeamAttendanceBoard(
            LocalDate date,
            AttendanceSummary counts,
            List<AttendanceResponse> present,
            List<AttendanceResponse> late,
            List<AttendanceResponse> onLeave,
            List<EmployeeResponse> absent
    ) {
    }

    public record ManualAttendanceRequest(
            @NotNull Long employeeId,
            @NotNull LocalDate attendanceDate,
            Instant clockInAt,
            Instant clockOutAt,
            @NotBlank String status,
            @Size(max = 300) String remarks
    ) {
    }

    // --------------------------------------------------------------- shift

    public record ShiftRequest(
            @NotBlank @Size(max = 80) String name,
            @NotNull LocalTime startTime,
            @NotNull LocalTime endTime,
            @PositiveOrZero int graceMinutes,
            BigDecimal halfDayHours,
            BigDecimal fullDayHours,
            @PositiveOrZero int breakMinutes,
            boolean nightShift,
            @NotBlank String weekOffs,
            boolean active
    ) {
    }

    public record ShiftResponse(
            Long id, String name, LocalTime startTime, LocalTime endTime, int graceMinutes,
            BigDecimal halfDayHours, BigDecimal fullDayHours, int breakMinutes,
            boolean nightShift, String weekOffs, boolean active, long assignedCount
    ) {
    }

    public record ShiftAssignmentRequest(
            @NotNull Long employeeId,
            @NotNull Long shiftId,
            @NotNull LocalDate effectiveFrom,
            LocalDate effectiveTo
    ) {
    }

    // --------------------------------------------------------------- leave

    public record LeaveTypeRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Size(max = 20) String code,
            @PositiveOrZero BigDecimal annualQuota,
            boolean paid,
            boolean carryForward,
            @PositiveOrZero BigDecimal maxCarryForward,
            boolean allowHalfDay,
            boolean requiresDocument,
            @PositiveOrZero int minNoticeDays,
            Integer maxConsecutiveDays,
            String applicableGender,
            boolean active
    ) {
    }

    public record LeaveTypeResponse(
            Long id, String name, String code, BigDecimal annualQuota, boolean paid,
            boolean carryForward, BigDecimal maxCarryForward, boolean allowHalfDay,
            boolean requiresDocument, int minNoticeDays, Integer maxConsecutiveDays,
            String applicableGender, boolean active
    ) {
    }

    public record ApplyLeaveRequest(
            Long employeeId,
            @NotNull Long leaveTypeId,
            @NotNull LocalDate fromDate,
            @NotNull LocalDate toDate,
            boolean halfDay,
            String halfDaySession,
            @NotBlank @Size(max = 500) String reason,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String contactDuringLeave,
            Long documentFileId
    ) {
    }

    public record LeaveDecisionRequest(
            @Size(max = 400) String comment
    ) {
    }

    public record LeaveRequestResponse(
            Long id, Long employeeId, String employeeName, Long leaveTypeId, String leaveTypeName,
            LocalDate fromDate, LocalDate toDate, boolean halfDay, String halfDaySession,
            BigDecimal days, String reason, String status, Long approverId, String approverName,
            Instant decidedAt, String decisionComment, Instant appliedAt, Long documentFileId
    ) {
    }

    public record LeaveBalanceResponse(
            Long leaveTypeId, String leaveTypeName, String leaveTypeCode, int year,
            BigDecimal opening, BigDecimal accrued, BigDecimal carriedForward,
            BigDecimal used, BigDecimal pending, BigDecimal available, boolean paid
    ) {
    }

    public record HolidayRequest(
            @NotBlank @Size(max = 120) String name,
            @NotNull LocalDate holidayDate,
            Long branchId,
            boolean optional,
            @Size(max = 300) String description
    ) {
    }

    public record HolidayResponse(
            Long id, String name, LocalDate holidayDate, Long branchId, String branchName,
            boolean optional, String description, String dayOfWeek
    ) {
    }

    // -------------------------------------------------------------- salary

    public record SalaryStructureRequest(
            @NotNull Long employeeId,
            @NotNull LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @PositiveOrZero BigDecimal basic,
            @PositiveOrZero BigDecimal hra,
            @PositiveOrZero BigDecimal conveyance,
            @PositiveOrZero BigDecimal medicalAllowance,
            @PositiveOrZero BigDecimal specialAllowance,
            @PositiveOrZero BigDecimal otherAllowance,
            @PositiveOrZero BigDecimal pfEmployee,
            @PositiveOrZero BigDecimal pfEmployer,
            @PositiveOrZero BigDecimal esicEmployee,
            @PositiveOrZero BigDecimal esicEmployer,
            @PositiveOrZero BigDecimal professionalTax,
            @PositiveOrZero BigDecimal tdsMonthly,
            boolean incentiveEligible,
            @Size(max = 300) String notes
    ) {
    }

    public record SalaryStructureResponse(
            Long id, Long employeeId, LocalDate effectiveFrom, LocalDate effectiveTo,
            BigDecimal ctcAnnual, BigDecimal basic, BigDecimal hra, BigDecimal conveyance,
            BigDecimal medicalAllowance, BigDecimal specialAllowance, BigDecimal otherAllowance,
            BigDecimal pfEmployee, BigDecimal esicEmployee, BigDecimal professionalTax,
            BigDecimal tdsMonthly, BigDecimal grossMonthly, BigDecimal netMonthly,
            boolean incentiveEligible
    ) {
    }

    public record PayrollRunRequest(
            @Min(1) @Max(12) int month,
            @Min(2000) @Max(2100) int year,
            List<Long> employeeIds,
            Long branchId,
            boolean overwriteDrafts
    ) {
    }

    public record PayrollRunResponse(
            int month, int year, int generated, int skipped, int locked,
            BigDecimal totalNetPay, List<String> warnings
    ) {
    }

    public record PayslipResponse(
            Long id, Long employeeId, String employeeName, String employeeCode,
            int periodMonth, int periodYear, BigDecimal workingDays, BigDecimal presentDays,
            BigDecimal paidLeaveDays, BigDecimal unpaidLeaveDays, BigDecimal overtimeHours,
            BigDecimal grossEarnings, BigDecimal totalDeductions, BigDecimal incentive,
            BigDecimal netPay, String status, Long pdfFileId, LocalDate paidOn,
            String paymentMode, Instant generatedAt
    ) {
    }

    public record MarkPaidRequest(
            @NotNull LocalDate paidOn,
            @NotBlank String paymentMode,
            @Size(max = 80) String paymentRef
    ) {
    }
}
