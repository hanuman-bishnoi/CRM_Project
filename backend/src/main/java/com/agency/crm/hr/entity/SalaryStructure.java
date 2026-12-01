package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "salary_structures")
@Getter
@Setter
public class SalaryStructure extends TenantEntity {

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;

    @Column(name = "effective_to")
    private LocalDate effectiveTo;

    @Column(name = "ctc_annual", nullable = false, precision = 14, scale = 2)
    private BigDecimal ctcAnnual = BigDecimal.ZERO;

    @Column(name = "basic", nullable = false, precision = 12, scale = 2)
    private BigDecimal basic = BigDecimal.ZERO;

    @Column(name = "hra", nullable = false, precision = 12, scale = 2)
    private BigDecimal hra = BigDecimal.ZERO;

    @Column(name = "conveyance", nullable = false, precision = 12, scale = 2)
    private BigDecimal conveyance = BigDecimal.ZERO;

    @Column(name = "medical_allowance", nullable = false, precision = 12, scale = 2)
    private BigDecimal medicalAllowance = BigDecimal.ZERO;

    @Column(name = "special_allowance", nullable = false, precision = 12, scale = 2)
    private BigDecimal specialAllowance = BigDecimal.ZERO;

    @Column(name = "other_allowance", nullable = false, precision = 12, scale = 2)
    private BigDecimal otherAllowance = BigDecimal.ZERO;

    @Column(name = "pf_employee", nullable = false, precision = 12, scale = 2)
    private BigDecimal pfEmployee = BigDecimal.ZERO;

    @Column(name = "pf_employer", nullable = false, precision = 12, scale = 2)
    private BigDecimal pfEmployer = BigDecimal.ZERO;

    @Column(name = "esic_employee", nullable = false, precision = 12, scale = 2)
    private BigDecimal esicEmployee = BigDecimal.ZERO;

    @Column(name = "esic_employer", nullable = false, precision = 12, scale = 2)
    private BigDecimal esicEmployer = BigDecimal.ZERO;

    @Column(name = "professional_tax", nullable = false, precision = 12, scale = 2)
    private BigDecimal professionalTax = BigDecimal.ZERO;

    @Column(name = "tds_monthly", nullable = false, precision = 12, scale = 2)
    private BigDecimal tdsMonthly = BigDecimal.ZERO;

    @Column(name = "gross_monthly", nullable = false, precision = 12, scale = 2)
    private BigDecimal grossMonthly = BigDecimal.ZERO;

    @Column(name = "net_monthly", nullable = false, precision = 12, scale = 2)
    private BigDecimal netMonthly = BigDecimal.ZERO;

    @Column(name = "incentive_eligible", nullable = false)
    private boolean incentiveEligible = false;

    @Column(name = "notes", length = 300)
    private String notes;

    public BigDecimal totalEarnings() {
        return basic.add(hra).add(conveyance).add(medicalAllowance)
                .add(specialAllowance).add(otherAllowance);
    }

    public BigDecimal totalDeductions() {
        return pfEmployee.add(esicEmployee).add(professionalTax).add(tdsMonthly);
    }
}
