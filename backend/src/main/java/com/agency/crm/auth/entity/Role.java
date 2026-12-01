package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.TenantEntity;
import com.agency.crm.common.security.DataScope;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "roles")
@Getter
@Setter
public class Role extends TenantEntity {

    /** Codes seeded in V23: ADMIN, MANAGER, TEAM_LEADER, SALES_EXECUTIVE, TELECALLER, HR, ... */
    @Column(name = "code", nullable = false, length = 50)
    private String code;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "description", length = 300)
    private String description;

    /** How much data this role sees: OWN, TEAM, BRANCH or ALL. */
    @Enumerated(EnumType.STRING)
    @Column(name = "data_scope", nullable = false, length = 20)
    private DataScope dataScope = DataScope.OWN;

    @Column(name = "is_system", nullable = false)
    private boolean system = false;

    @Column(name = "rank_order", nullable = false)
    private int rankOrder = 100;

    public boolean isAdmin() {
        return "ADMIN".equals(code);
    }
}
