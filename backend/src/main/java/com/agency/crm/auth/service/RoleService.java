package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.UserDtos.PermissionResponse;
import com.agency.crm.auth.dto.UserDtos.RoleResponse;
import com.agency.crm.auth.dto.UserDtos.SaveRoleRequest;
import com.agency.crm.auth.entity.Permission;
import com.agency.crm.auth.entity.Role;
import com.agency.crm.auth.entity.RolePermission;
import com.agency.crm.auth.repository.PermissionRepository;
import com.agency.crm.auth.repository.RolePermissionRepository;
import com.agency.crm.auth.repository.RoleRepository;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.PermissionCache;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** Roles and the permission matrix (blueprint screen AC-05). */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RoleService {

    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserRepository userRepository;
    private final PermissionCache permissionCache;
    private final AuditService auditService;

    public List<RoleResponse> listRoles() {
        return roleRepository.findByDeletedAtIsNullOrderByRankOrderAscNameAsc().stream()
                .map(this::toResponse)
                .toList();
    }

    public RoleResponse get(Long id) {
        return toResponse(roleRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Role", id)));
    }

    public List<PermissionResponse> listPermissions() {
        return permissionRepository.findAllByOrderByModuleAscActionAsc().stream()
                .map(permission -> new PermissionResponse(permission.getId(), permission.getCode(),
                        permission.getModule(), permission.getAction(), permission.getDescription()))
                .toList();
    }

    @Transactional
    public RoleResponse create(SaveRoleRequest request) {
        String code = request.code().trim().toUpperCase();
        if (roleRepository.existsByCodeAndDeletedAtIsNull(code)) {
            throw new DuplicateException("A role with code " + code + " already exists");
        }

        Role role = new Role();
        role.setCode(code);
        role.setName(request.name().trim());
        role.setDescription(request.description());
        role.setDataScope(parseScope(request.dataScope()));
        role.setSystem(false);
        role.setRankOrder(50);

        Role saved = roleRepository.save(role);
        replacePermissions(saved, request.permissions());

        auditService.record("Role", saved.getId(), AuditLog.Action.CREATE, "Created role " + code);
        return toResponse(saved);
    }

    @Transactional
    public RoleResponse update(Long id, SaveRoleRequest request) {
        Role role = roleRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Role", id));

        if (role.isAdmin() && !DataScope.ALL.name().equals(request.dataScope())) {
            throw new BusinessRuleException("ADMIN_SCOPE_FIXED", "The Admin role must keep the ALL data scope");
        }

        Map<String, Object> before = Map.of("name", role.getName(),
                "dataScope", role.getDataScope().name(),
                "permissionCount", rolePermissionRepository.countByRoleIdAndDeletedAtIsNull(id));

        role.setName(request.name().trim());
        role.setDescription(request.description());
        role.setDataScope(parseScope(request.dataScope()));
        Role saved = roleRepository.save(role);

        if (request.permissions() != null) {
            replacePermissions(saved, request.permissions());
        }

        auditService.recordChange("Role", id, AuditLog.Action.PERMISSION_CHANGE, before,
                Map.of("name", saved.getName(), "dataScope", saved.getDataScope().name(),
                        "permissionCount", request.permissions() == null ? -1 : request.permissions().size()));
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Role role = roleRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Role", id));
        if (role.isSystem()) {
            throw new BusinessRuleException("SYSTEM_ROLE", "Built-in roles cannot be deleted");
        }
        long users = userRepository.countByRoleIdAndDeletedAtIsNull(id);
        if (users > 0) {
            throw new BusinessRuleException("ROLE_IN_USE",
                    users + " user(s) still have this role. Move them first.");
        }
        role.softDelete();
        roleRepository.save(role);
        permissionCache.invalidate(id);
        auditService.record("Role", id, AuditLog.Action.DELETE, "Deleted role " + role.getCode());
    }

    private void replacePermissions(Role role, List<String> permissionCodes) {
        rolePermissionRepository.deleteAllByRoleId(role.getId());
        if (permissionCodes == null || permissionCodes.isEmpty()) {
            permissionCache.invalidate(role.getId());
            return;
        }

        List<Permission> permissions = permissionRepository.findByCodeIn(permissionCodes);
        if (permissions.size() != permissionCodes.stream().distinct().count()) {
            List<String> known = permissions.stream().map(Permission::getCode).toList();
            List<String> unknown = permissionCodes.stream().distinct()
                    .filter(code -> !known.contains(code))
                    .toList();
            throw new BusinessRuleException("UNKNOWN_PERMISSION", "Unknown permission codes: " + unknown);
        }

        List<RolePermission> links = permissions.stream()
                .map(permission -> RolePermission.of(role.getId(), permission.getId()))
                .toList();
        rolePermissionRepository.saveAll(links);
        permissionCache.invalidate(role.getId());
        log.info("Role {} now has {} permissions", role.getCode(), links.size());
    }

    private RoleResponse toResponse(Role role) {
        return new RoleResponse(role.getId(), role.getCode(), role.getName(), role.getDescription(),
                role.getDataScope().name(), role.isSystem(), role.getRankOrder(),
                userRepository.countByRoleIdAndDeletedAtIsNull(role.getId()),
                permissionRepository.findCodesByRoleId(role.getId()));
    }

    private DataScope parseScope(String raw) {
        try {
            return DataScope.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_SCOPE", "Data scope must be OWN, TEAM, BRANCH or ALL");
        }
    }
}
