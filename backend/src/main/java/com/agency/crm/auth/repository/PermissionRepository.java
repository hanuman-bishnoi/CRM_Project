package com.agency.crm.auth.repository;

import com.agency.crm.auth.entity.Permission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface PermissionRepository extends JpaRepository<Permission, Long> {

    Optional<Permission> findByCode(String code);

    List<Permission> findByCodeIn(List<String> codes);

    List<Permission> findAllByOrderByModuleAscActionAsc();

    /** Permission codes granted to a role, resolved through role_permissions. */
    @Query("""
           select p.code from Permission p
           where p.id in (select rp.permissionId from RolePermission rp
                          where rp.roleId = :roleId and rp.deletedAt is null)
           """)
    List<String> findCodesByRoleId(@Param("roleId") Long roleId);
}
