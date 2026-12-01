package com.agency.crm.hr.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.hr.dto.HrDtos.MarkPaidRequest;
import com.agency.crm.hr.dto.HrDtos.PayrollRunRequest;
import com.agency.crm.hr.dto.HrDtos.PayrollRunResponse;
import com.agency.crm.hr.dto.HrDtos.PayslipResponse;
import com.agency.crm.hr.dto.HrDtos.SalaryStructureRequest;
import com.agency.crm.hr.dto.HrDtos.SalaryStructureResponse;
import com.agency.crm.hr.entity.Employee;
import com.agency.crm.hr.entity.Payslip;
import com.agency.crm.hr.entity.SalaryStructure;
import com.agency.crm.hr.repository.EmployeeRepository;
import com.agency.crm.hr.repository.PayslipRepository;
import com.agency.crm.hr.repository.SalaryStructureRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Salary structures, the monthly payroll run and payslip PDFs
 * (blueprint module 6, screens HR-20 to HR-24).
 *
 * <p>Pay is prorated on attendance: present days plus paid leave, out of the
 * month's working days. A locked or paid payslip is never regenerated.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PayrollService {

    private final PayslipRepository payslipRepository;
    private final SalaryStructureRepository structureRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceService attendanceService;
    private final LeaveService leaveService;
    private final PdfService pdfService;
    private final FileService fileService;
    private final TenantService tenantService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // --------------------------------------------------- salary structures

    public List<SalaryStructureResponse> structures(Long employeeId) {
        return structureRepository
                .findByEmployeeIdAndDeletedAtIsNullOrderByEffectiveFromDesc(employeeId).stream()
                .map(this::toStructureResponse)
                .toList();
    }

    @Transactional
    public SalaryStructureResponse saveStructure(SalaryStructureRequest request) {
        Employee employee = employeeRepository.findByIdAndDeletedAtIsNull(request.employeeId())
                .orElseThrow(() -> new NotFoundException("Employee", request.employeeId()));

        // Close the previous open structure the day before this one starts.
        structureRepository.findCurrent(employee.getId(), request.effectiveFrom())
                .ifPresent(previous -> {
                    if (previous.getEffectiveTo() == null) {
                        previous.setEffectiveTo(request.effectiveFrom().minusDays(1));
                        structureRepository.save(previous);
                    }
                });

        SalaryStructure structure = new SalaryStructure();
        structure.setEmployeeId(employee.getId());
        structure.setEffectiveFrom(request.effectiveFrom());
        structure.setEffectiveTo(request.effectiveTo());
        structure.setBasic(MoneyUtil.nullSafe(request.basic()));
        structure.setHra(MoneyUtil.nullSafe(request.hra()));
        structure.setConveyance(MoneyUtil.nullSafe(request.conveyance()));
        structure.setMedicalAllowance(MoneyUtil.nullSafe(request.medicalAllowance()));
        structure.setSpecialAllowance(MoneyUtil.nullSafe(request.specialAllowance()));
        structure.setOtherAllowance(MoneyUtil.nullSafe(request.otherAllowance()));
        structure.setPfEmployee(MoneyUtil.nullSafe(request.pfEmployee()));
        structure.setPfEmployer(MoneyUtil.nullSafe(request.pfEmployer()));
        structure.setEsicEmployee(MoneyUtil.nullSafe(request.esicEmployee()));
        structure.setEsicEmployer(MoneyUtil.nullSafe(request.esicEmployer()));
        structure.setProfessionalTax(MoneyUtil.nullSafe(request.professionalTax()));
        structure.setTdsMonthly(MoneyUtil.nullSafe(request.tdsMonthly()));
        structure.setIncentiveEligible(request.incentiveEligible());
        structure.setNotes(request.notes());

        BigDecimal gross = structure.totalEarnings();
        BigDecimal deductions = structure.totalDeductions();
        structure.setGrossMonthly(MoneyUtil.scale(gross));
        structure.setNetMonthly(MoneyUtil.scale(gross.subtract(deductions)));
        structure.setCtcAnnual(MoneyUtil.scale(gross.add(structure.getPfEmployer())
                .add(structure.getEsicEmployer()).multiply(BigDecimal.valueOf(12))));

        SalaryStructure saved = structureRepository.save(structure);
        auditService.recordSensitive("SalaryStructure", saved.getId(), AuditLog.Action.CREATE,
                "Salary structure for " + employee.getEmployeeCode()
                        + " effective " + saved.getEffectiveFrom());
        return toStructureResponse(saved);
    }

    // ------------------------------------------------------- payroll run

    @Transactional
    public PayrollRunResponse run(PayrollRunRequest request) {
        YearMonth period = YearMonth.of(request.year(), request.month());
        if (period.isAfter(YearMonth.now())) {
            throw new BusinessRuleException("FUTURE_PERIOD", "Payroll cannot run for a future month");
        }

        LocalDate periodStart = period.atDay(1);
        LocalDate periodEnd = period.atEndOfMonth();

        List<Employee> employees = resolveEmployees(request);
        if (employees.isEmpty()) {
            throw new BusinessRuleException("NO_EMPLOYEES", "No employees matched this payroll run");
        }

        int generated = 0;
        int skipped = 0;
        int lockedCount = 0;
        BigDecimal totalNet = BigDecimal.ZERO;
        List<String> warnings = new ArrayList<>();

        for (Employee employee : employees) {
            try {
                Payslip existing = payslipRepository
                        .findByEmployeeIdAndPeriodYearAndPeriodMonthAndDeletedAtIsNull(
                                employee.getId(), request.year(), request.month())
                        .orElse(null);

                if (existing != null && existing.isLocked()) {
                    lockedCount++;
                    continue;
                }
                if (existing != null && !request.overwriteDrafts()) {
                    skipped++;
                    warnings.add(employee.getEmployeeCode() + ": payslip already exists (draft)");
                    continue;
                }

                SalaryStructure structure = structureRepository
                        .findCurrent(employee.getId(), periodEnd)
                        .orElse(null);
                if (structure == null) {
                    skipped++;
                    warnings.add(employee.getEmployeeCode() + ": no salary structure for this month");
                    continue;
                }

                Payslip payslip = existing == null ? new Payslip() : existing;
                buildPayslip(payslip, employee, structure, periodStart, periodEnd,
                        request.year(), request.month());
                Payslip saved = payslipRepository.save(payslip);
                totalNet = totalNet.add(saved.getNetPay());
                generated++;
            } catch (RuntimeException ex) {
                skipped++;
                warnings.add(employee.getEmployeeCode() + ": " + ex.getMessage());
                log.warn("Payroll failed for employee {}: {}", employee.getId(), ex.getMessage());
            }
        }

        auditService.recordSensitive("Payslip", null, AuditLog.Action.CREATE,
                "Payroll run %02d/%d: %d generated, %d skipped, %d locked"
                        .formatted(request.month(), request.year(), generated, skipped, lockedCount));

        return new PayrollRunResponse(request.month(), request.year(), generated, skipped,
                lockedCount, MoneyUtil.scale(totalNet), warnings);
    }

    private void buildPayslip(Payslip payslip, Employee employee, SalaryStructure structure,
                              LocalDate periodStart, LocalDate periodEnd, int year, int month) {
        int daysInMonth = periodEnd.getDayOfMonth();
        long nonWorking = attendanceService.nonWorkingDays(employee.getId(), periodStart, periodEnd);
        BigDecimal workingDays = BigDecimal.valueOf(daysInMonth - nonWorking);
        if (workingDays.signum() <= 0) {
            workingDays = BigDecimal.valueOf(daysInMonth);
        }

        BigDecimal presentDays = attendanceService.workedDays(employee.getId(), periodStart, periodEnd);
        BigDecimal[] leaveDays = leaveService.leaveDaysForPayroll(employee.getId(), periodStart, periodEnd);
        BigDecimal paidLeave = leaveDays[0];
        BigDecimal unpaidLeave = leaveDays[1];
        BigDecimal overtimeHours = attendanceService.overtimeHours(employee.getId(), periodStart, periodEnd);

        // Paid days cannot exceed the month's working days.
        BigDecimal payableDays = presentDays.add(paidLeave).min(workingDays);
        BigDecimal factor = payableDays.divide(workingDays, 6, RoundingMode.HALF_UP);

        Map<String, Object> earnings = new LinkedHashMap<>();
        earnings.put("Basic", prorate(structure.getBasic(), factor));
        earnings.put("HRA", prorate(structure.getHra(), factor));
        earnings.put("Conveyance", prorate(structure.getConveyance(), factor));
        earnings.put("Medical allowance", prorate(structure.getMedicalAllowance(), factor));
        earnings.put("Special allowance", prorate(structure.getSpecialAllowance(), factor));
        earnings.put("Other allowance", prorate(structure.getOtherAllowance(), factor));

        BigDecimal gross = earnings.values().stream()
                .map(value -> (BigDecimal) value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, Object> deductions = new LinkedHashMap<>();
        deductions.put("PF (employee)", MoneyUtil.scale(structure.getPfEmployee()));
        deductions.put("ESIC (employee)", MoneyUtil.scale(structure.getEsicEmployee()));
        deductions.put("Professional tax", MoneyUtil.scale(structure.getProfessionalTax()));
        deductions.put("TDS", MoneyUtil.scale(structure.getTdsMonthly()));

        BigDecimal totalDeductions = deductions.values().stream()
                .map(value -> (BigDecimal) value)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        payslip.setEmployeeId(employee.getId());
        payslip.setSalaryStructureId(structure.getId());
        payslip.setPeriodMonth(month);
        payslip.setPeriodYear(year);
        payslip.setWorkingDays(workingDays.setScale(1, RoundingMode.HALF_UP));
        payslip.setPresentDays(presentDays);
        payslip.setPaidLeaveDays(paidLeave);
        payslip.setUnpaidLeaveDays(unpaidLeave);
        payslip.setOvertimeHours(overtimeHours);
        payslip.setGrossEarnings(MoneyUtil.scale(gross));
        payslip.setTotalDeductions(MoneyUtil.scale(totalDeductions));
        payslip.setIncentive(BigDecimal.ZERO);
        payslip.setNetPay(MoneyUtil.scale(gross.subtract(totalDeductions)));
        payslip.setEarningsJson(writeJson(earnings));
        payslip.setDeductionsJson(writeJson(deductions));
        payslip.setStatus(Payslip.Status.GENERATED);
        payslip.setGeneratedBy(SecurityUtils.currentUserId());
        payslip.setGeneratedAt(Instant.now());
    }

    private BigDecimal prorate(BigDecimal amount, BigDecimal factor) {
        return MoneyUtil.scale(MoneyUtil.nullSafe(amount).multiply(factor));
    }

    private List<Employee> resolveEmployees(PayrollRunRequest request) {
        if (request.employeeIds() != null && !request.employeeIds().isEmpty()) {
            return request.employeeIds().stream()
                    .map(employeeRepository::findByIdAndDeletedAtIsNull)
                    .flatMap(java.util.Optional::stream)
                    .toList();
        }
        if (request.branchId() != null) {
            return employeeRepository.findByBranchIdAndStatusAndDeletedAtIsNull(
                    request.branchId(), Employee.Status.ACTIVE);
        }
        return employeeRepository.findByStatusAndDeletedAtIsNull(Employee.Status.ACTIVE);
    }

    // ---------------------------------------------------------- payslips

    public Page<PayslipResponse> listForPeriod(int year, int month, Pageable pageable) {
        return payslipRepository.findByPeriodYearAndPeriodMonthAndDeletedAtIsNull(year, month, pageable)
                .map(this::toPayslipResponse);
    }

    public Page<PayslipResponse> myPayslips(Pageable pageable) {
        Employee employee = attendanceService.currentEmployee();
        return payslipRepository
                .findByEmployeeIdAndDeletedAtIsNullOrderByPeriodYearDescPeriodMonthDesc(
                        employee.getId(), pageable)
                .map(this::toPayslipResponse);
    }

    public PayslipResponse get(Long id) {
        return toPayslipResponse(requirePayslip(id));
    }

    @Transactional
    public PayslipResponse lock(Long id) {
        Payslip payslip = requirePayslip(id);
        if (payslip.getStatus() == Payslip.Status.DRAFT) {
            throw new BusinessRuleException("PAYSLIP_DRAFT", "Generate the payslip before locking it");
        }
        payslip.setStatus(Payslip.Status.LOCKED);
        Payslip saved = payslipRepository.save(payslip);
        auditService.recordSensitive("Payslip", id, AuditLog.Action.APPROVE, "Payslip locked");
        return toPayslipResponse(saved);
    }

    @Transactional
    public PayslipResponse markPaid(Long id, MarkPaidRequest request) {
        Payslip payslip = requirePayslip(id);
        payslip.setStatus(Payslip.Status.PAID);
        payslip.setPaidOn(request.paidOn());
        payslip.setPaymentMode(request.paymentMode());
        payslip.setPaymentRef(request.paymentRef());
        Payslip saved = payslipRepository.save(payslip);
        auditService.recordSensitive("Payslip", id, AuditLog.Action.UPDATE,
                "Marked paid on " + request.paidOn() + " via " + request.paymentMode());
        return toPayslipResponse(saved);
    }

    /** Builds the payslip PDF, caches it as a file and returns the bytes. */
    @Transactional
    public byte[] pdf(Long id) {
        Payslip payslip = requirePayslip(id);
        Employee employee = employeeRepository.findByIdAndDeletedAtIsNull(payslip.getEmployeeId())
                .orElseThrow(() -> new NotFoundException("Employee", payslip.getEmployeeId()));
        Tenant tenant = tenantService.getById(TenantContext.require());

        Map<String, Object> model = new LinkedHashMap<>();
        model.put("tenantName", tenant.getName());
        model.put("tenantAddress", buildAddress(tenant));
        model.put("employeeName", employee.fullName());
        model.put("employeeCode", employee.getEmployeeCode());
        model.put("joinedOn", employee.getJoinedOn());
        model.put("bankName", employee.getBankName());
        model.put("period", "%02d/%d".formatted(payslip.getPeriodMonth(), payslip.getPeriodYear()));
        model.put("workingDays", payslip.getWorkingDays());
        model.put("presentDays", payslip.getPresentDays());
        model.put("paidLeaveDays", payslip.getPaidLeaveDays());
        model.put("unpaidLeaveDays", payslip.getUnpaidLeaveDays());
        model.put("earnings", readMap(payslip.getEarningsJson()));
        model.put("deductions", readMap(payslip.getDeductionsJson()));
        model.put("grossEarnings", MoneyUtil.formatIndian(payslip.getGrossEarnings()));
        model.put("totalDeductions", MoneyUtil.formatIndian(payslip.getTotalDeductions()));
        model.put("netPay", MoneyUtil.formatIndian(payslip.getNetPay()));
        model.put("netPayWords", MoneyUtil.inWords(payslip.getNetPay()));
        model.put("generatedAt", LocalDate.now());

        byte[] content = pdfService.render("payslip", model);

        FileUpload stored = fileService.storeGenerated(content,
                "payslip-%s-%02d-%d.pdf".formatted(employee.getEmployeeCode(),
                        payslip.getPeriodMonth(), payslip.getPeriodYear()),
                "pdf", "application/pdf", FileUpload.Category.PAYSLIP, "PAYSLIP", payslip.getId());
        payslip.setPdfFileId(stored.getId());
        payslipRepository.save(payslip);

        auditService.recordSensitive("Payslip", id, AuditLog.Action.DOWNLOAD, "Payslip PDF generated");
        return content;
    }

    private String buildAddress(Tenant tenant) {
        return String.join(", ", java.util.stream.Stream.of(tenant.getAddressLine1(),
                        tenant.getCity(), tenant.getState(), tenant.getPincode())
                .filter(part -> part != null && !part.isBlank())
                .toList());
    }

    private Payslip requirePayslip(Long id) {
        return payslipRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Payslip", id));
    }

    private PayslipResponse toPayslipResponse(Payslip payslip) {
        Employee employee = employeeRepository.findByIdAndDeletedAtIsNull(payslip.getEmployeeId())
                .orElse(null);
        return new PayslipResponse(payslip.getId(), payslip.getEmployeeId(),
                employee == null ? null : employee.fullName(),
                employee == null ? null : employee.getEmployeeCode(),
                payslip.getPeriodMonth(), payslip.getPeriodYear(), payslip.getWorkingDays(),
                payslip.getPresentDays(), payslip.getPaidLeaveDays(), payslip.getUnpaidLeaveDays(),
                payslip.getOvertimeHours(), payslip.getGrossEarnings(), payslip.getTotalDeductions(),
                payslip.getIncentive(), payslip.getNetPay(), payslip.getStatus().name(),
                payslip.getPdfFileId(), payslip.getPaidOn(), payslip.getPaymentMode(),
                payslip.getGeneratedAt());
    }

    private SalaryStructureResponse toStructureResponse(SalaryStructure structure) {
        return new SalaryStructureResponse(structure.getId(), structure.getEmployeeId(),
                structure.getEffectiveFrom(), structure.getEffectiveTo(), structure.getCtcAnnual(),
                structure.getBasic(), structure.getHra(), structure.getConveyance(),
                structure.getMedicalAllowance(), structure.getSpecialAllowance(),
                structure.getOtherAllowance(), structure.getPfEmployee(), structure.getEsicEmployee(),
                structure.getProfessionalTax(), structure.getTdsMonthly(), structure.getGrossMonthly(),
                structure.getNetMonthly(), structure.isIncentiveEligible());
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> readMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, Map.class);
        } catch (Exception ex) {
            return Map.of();
        }
    }
}
