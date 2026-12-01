package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "holidays")
@Getter
@Setter
public class Holiday extends TenantEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "holiday_date", nullable = false)
    private LocalDate holidayDate;

    /** Null means the holiday applies to every branch. */
    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "is_optional", nullable = false)
    private boolean optional = false;

    @Column(name = "description", length = 300)
    private String description;
}
