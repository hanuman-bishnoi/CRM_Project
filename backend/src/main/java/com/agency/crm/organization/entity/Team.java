package com.agency.crm.organization.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "teams")
@Getter
@Setter
public class Team extends TenantEntity {

    public enum TeamType { TELECALLER, SALES, HR, PHARMACY, DELIVERY, SUPPORT, OTHER }

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "code", length = 30)
    private String code;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "department_id")
    private Long departmentId;

    @Column(name = "leader_id")
    private Long leaderId;

    @Enumerated(EnumType.STRING)
    @Column(name = "team_type", nullable = false, length = 30)
    private TeamType teamType = TeamType.TELECALLER;

    /** Round-robin lead assignment for this team. */
    @Column(name = "auto_assign_enabled", nullable = false)
    private boolean autoAssignEnabled = false;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
