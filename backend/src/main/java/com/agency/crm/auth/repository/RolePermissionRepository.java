package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.RolePermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface RolePermissionRepository extends JpaRepository<RolePermission, Long> {

    List<RolePermission> findByRoleIdAndDeletedAtIsNull(Long roleId);

    @Modifying
    @Query("delete from RolePermission rp where rp.roleId = :roleId")
    void deleteAllByRoleId(@Param("roleId") Long roleId);

    long countByRoleIdAndDeletedAtIsNull(Long roleId);
}
