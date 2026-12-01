package com.agency.crm.organization.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "departments")
@Getter
@Setter
public class Department extends TenantEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "code", length = 30)
    private String code;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "head_user_id")
    private Long headUserId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
