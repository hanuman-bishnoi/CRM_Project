package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "pipelines")
@Getter
@Setter
public class Pipeline extends TenantEntity {

    @Column(name = "name", nullable = false, length = 120)
    private String name;

    @Column(name = "is_default", nullable = false)
    private boolean defaultPipeline = false;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
