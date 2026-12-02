package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** Active ingredient. Two medicines sharing every salt are generic alternatives. */
@Entity
@Table(name = "salts")
@Getter
@Setter
public class Salt extends TenantEntity {

    @Column(name = "name", nullable = false, length = 180)
    private String name;

    @Column(name = "therapeutic_class", length = 150)
    private String therapeuticClass;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
