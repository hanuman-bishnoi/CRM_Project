package com.agency.crm.organization.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "designations")
@Getter
@Setter
public class Designation extends TenantEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "department_id")
    private Long departmentId;

    /** Lower number means more senior; drives the hierarchy view. */
    @Column(name = "level_order", nullable = false)
    private int levelOrder = 100;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
