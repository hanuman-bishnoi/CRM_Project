package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "lead_statuses")
@Getter
@Setter
public class LeadStatus extends TenantEntity {

    public enum StageType { OPEN, IN_PROGRESS, WON, LOST }

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "color", length = 9)
    private String color;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 100;

    @Enumerated(EnumType.STRING)
    @Column(name = "stage_type", nullable = false, length = 20)
    private StageType stageType = StageType.OPEN;

    @Column(name = "is_default", nullable = false)
    private boolean defaultStatus = false;

    /** A closed lead cannot be edited (blueprint 8.2 business rule). */
    @Column(name = "is_closed", nullable = false)
    private boolean closed = false;

    @Column(name = "requires_reason", nullable = false)
    private boolean requiresReason = false;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
