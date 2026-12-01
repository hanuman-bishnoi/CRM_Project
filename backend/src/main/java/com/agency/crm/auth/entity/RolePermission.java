package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "role_permissions")
@Getter
@Setter
public class RolePermission extends TenantEntity {

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "permission_id", nullable = false)
    private Long permissionId;

    public static RolePermission of(Long roleId, Long permissionId) {
        RolePermission link = new RolePermission();
        link.setRoleId(roleId);
        link.setPermissionId(permissionId);
        return link;
    }
}
