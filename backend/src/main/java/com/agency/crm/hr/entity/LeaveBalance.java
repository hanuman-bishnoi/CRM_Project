package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

/**
 * Per employee, per leave type, per year. {@code pending} holds days locked by
 * requests awaiting approval, so two overlapping requests cannot both fit into
 * the same remaining balance.
 */
@Entity
@Table(name = "leave_balances")
@Getter
@Setter
public class LeaveBalance extends TenantEntity {

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "leave_type_id", nullable = false)
    private Long leaveTypeId;

    @Column(name = "year", nullable = false)
    private int year;

    @Column(name = "opening", nullable = false, precision = 5, scale = 1)
    private BigDecimal opening = BigDecimal.ZERO;

    @Column(name = "accrued", nullable = false, precision = 5, scale = 1)
    private BigDecimal accrued = BigDecimal.ZERO;

    @Column(name = "used", nullable = false, precision = 5, scale = 1)
    private BigDecimal used = BigDecimal.ZERO;

    @Column(name = "pending", nullable = false, precision = 5, scale = 1)
    private BigDecimal pending = BigDecimal.ZERO;

    @Column(name = "carried_forward", nullable = false, precision = 5, scale = 1)
    private BigDecimal carriedForward = BigDecimal.ZERO;

    /** Days still available: opening + accrued + carried forward - used - pending. */
    public BigDecimal available() {
        return opening.add(accrued).add(carriedForward).subtract(used).subtract(pending);
    }
}
