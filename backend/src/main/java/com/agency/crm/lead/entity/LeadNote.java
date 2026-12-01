package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "lead_notes")
@Getter
@Setter
public class LeadNote extends TenantEntity {

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Column(name = "note", nullable = false, columnDefinition = "text")
    private String note;

    @Column(name = "is_pinned", nullable = false)
    private boolean pinned = false;
}
