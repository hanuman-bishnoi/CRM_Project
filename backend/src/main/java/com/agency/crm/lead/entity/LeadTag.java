package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "lead_tags")
@Getter
@Setter
public class LeadTag extends TenantEntity {

    @Column(name = "name", nullable = false, length = 60)
    private String name;

    @Column(name = "color", length = 9)
    private String color;
}
