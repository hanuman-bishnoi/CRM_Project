package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "leave_types")
@Getter
@Setter
public class LeaveType extends TenantEntity {

    public enum Gender { MALE, FEMALE }

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "code", nullable = false, length = 20)
    private String code;

    @Column(name = "annual_quota", nullable = false, precision = 5, scale = 1)
    private BigDecimal annualQuota = BigDecimal.ZERO;

    @Column(name = "is_paid", nullable = false)
    private boolean paid = true;

    @Column(name = "carry_forward", nullable = false)
    private boolean carryForward = false;

    @Column(name = "max_carry_forward", nullable = false, precision = 5, scale = 1)
    private BigDecimal maxCarryForward = BigDecimal.ZERO;

    @Column(name = "allow_half_day", nullable = false)
    private boolean allowHalfDay = true;

    @Column(name = "requires_document", nullable = false)
    private boolean requiresDocument = false;

    @Column(name = "min_notice_days", nullable = false)
    private int minNoticeDays = 0;

    @Column(name = "max_consecutive_days")
    private Integer maxConsecutiveDays;

    @Enumerated(EnumType.STRING)
    @Column(name = "applicable_gender", length = 10)
    private Gender applicableGender;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
