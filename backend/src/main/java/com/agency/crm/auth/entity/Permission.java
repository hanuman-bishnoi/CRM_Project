package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * Global MODULE_ACTION catalog (LEAD_CREATE, CALL_RECORDING_PLAY,
 * ATTENDANCE_APPROVE...). Shared by all tenants, so not tenant-scoped.
 */
@Entity
@Table(name = "permissions")
@Getter
@Setter
public class Permission extends BaseEntity {

    @Column(name = "code", nullable = false, length = 80)
    private String code;

    @Column(name = "module", nullable = false, length = 50)
    private String module;

    @Column(name = "action", nullable = false, length = 30)
    private String action;

    @Column(name = "description", length = 250)
    private String description;
}
