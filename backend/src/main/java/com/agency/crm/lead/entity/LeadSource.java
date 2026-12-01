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
@Table(name = "lead_sources")
@Getter
@Setter
public class LeadSource extends TenantEntity {

    /** V1 sources: manual entry and Excel/CSV import (ad leads arrive as CSV). */
    public enum Channel { MANUAL, IMPORT, REFERRAL, WALK_IN, INBOUND_CALL, WEBSITE, OTHER }

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 30)
    private Channel channel = Channel.MANUAL;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 100;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
