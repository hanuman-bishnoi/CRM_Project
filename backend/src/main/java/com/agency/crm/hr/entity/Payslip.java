package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "payslips")
@Getter
@Setter
public class Payslip extends TenantEntity {

    public enum Status { DRAFT, GENERATED, LOCKED, PAID, CANCELLED }

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "salary_structure_id")
    private Long salaryStructureId;

    @Column(name = "period_month", nullable = false)
    private int periodMonth;

    @Column(name = "period_year", nullable = false)
    private int periodYear;

    @Column(name = "working_days", nullable = false, precision = 5, scale = 1)
    private BigDecimal workingDays = BigDecimal.ZERO;

    @Column(name = "present_days", nullable = false, precision = 5, scale = 1)
    private BigDecimal presentDays = BigDecimal.ZERO;

    @Column(name = "paid_leave_days", nullable = false, precision = 5, scale = 1)
    private BigDecimal paidLeaveDays = BigDecimal.ZERO;

    @Column(name = "unpaid_leave_days", nullable = false, precision = 5, scale = 1)
    private BigDecimal unpaidLeaveDays = BigDecimal.ZERO;

    @Column(name = "overtime_hours", nullable = false, precision = 6, scale = 2)
    private BigDecimal overtimeHours = BigDecimal.ZERO;

    @Column(name = "gross_earnings", nullable = false, precision = 12, scale = 2)
    private BigDecimal grossEarnings = BigDecimal.ZERO;

    @Column(name = "total_deductions", nullable = false, precision = 12, scale = 2)
    private BigDecimal totalDeductions = BigDecimal.ZERO;

    @Column(name = "incentive", nullable = false, precision = 12, scale = 2)
    private BigDecimal incentive = BigDecimal.ZERO;

    @Column(name = "net_pay", nullable = false, precision = 12, scale = 2)
    private BigDecimal netPay = BigDecimal.ZERO;

    /** Line items as JSON so a payslip keeps the exact breakdown it was generated with. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "earnings_json", columnDefinition = "jsonb")
    private String earningsJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "deductions_json", columnDefinition = "jsonb")
    private String deductionsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Column(name = "pdf_file_id")
    private Long pdfFileId;

    @Column(name = "paid_on")
    private LocalDate paidOn;

    @Column(name = "payment_mode", length = 20)
    private String paymentMode;

    @Column(name = "payment_ref", length = 80)
    private String paymentRef;

    @Column(name = "generated_by")
    private Long generatedBy;

    @Column(name = "generated_at")
    private Instant generatedAt;

    public boolean isLocked() {
        return status == Status.LOCKED || status == Status.PAID;
    }
}
