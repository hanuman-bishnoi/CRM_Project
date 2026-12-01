package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.AuthDtos.CurrentUserResponse;
import com.agency.crm.auth.dto.UserDtos.CreateUserRequest;
import com.agency.crm.auth.dto.UserDtos.ResetUserPasswordRequest;
import com.agency.crm.auth.dto.UserDtos.UpdateStatusRequest;
import com.agency.crm.auth.dto.UserDtos.UpdateUserRequest;
import com.agency.crm.auth.dto.UserDtos.UserResponse;
import com.agency.crm.auth.dto.UserDtos.UserSummary;
import com.agency.crm.auth.entity.Role;
import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.RoleRepository;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.PermissionCache;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.security.UserPrincipal;
import com.agency.crm.common.tenant.Tenant;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** User administration: create, edit, activate/deactivate, unlock, reset password. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class UserService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final PermissionCache permissionCache;
    private final AuthService authService;
    private final AuditService auditService;
    private final TenantService tenantService;

    public Page<User> search(String query, Long roleId, Long branchId, Long teamId,
                             User.Status status, Pageable pageable) {
        Specification<User> spec = (root, criteriaQuery, builder) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            if (query != null && !query.isBlank()) {
                String like = "%" + query.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("name")), like),
                        builder.like(builder.lower(root.get("email")), like),
                        builder.like(root.get("phone"), like)));
            }
            if (roleId != null) {
                predicates.add(builder.equal(root.get("roleId"), roleId));
            }
            if (branchId != null) {
                predicates.add(builder.equal(root.get("branchId"), branchId));
            }
            if (teamId != null) {
                predicates.add(builder.equal(root.get("teamId"), teamId));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            return builder.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
        return userRepository.findAll(spec, pageable);
    }

    public User getEntity(Long id) {
        return userRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("User", id));
    }

    public UserResponse get(Long id) {
        return toResponse(getEntity(id));
    }

    public List<UserSummary> listAssignableUsers(Long teamId) {
        List<User> users = teamId == null
                ? userRepository.findAll().stream().filter(user -> !user.isDeleted()).toList()
                : userRepository.findByTeamIdAndStatusAndDeletedAtIsNull(teamId, User.Status.ACTIVE);
        return users.stream()
                .filter(user -> user.getStatus() == User.Status.ACTIVE)
                .map(user -> new UserSummary(user.getId(), user.getName(),
                        roleCodeOf(user.getRoleId()), user.getStatus().name()))
                .toList();
    }

    @Transactional
    public UserResponse create(CreateUserRequest request) {
        Role role = roleRepository.findByIdAndDeletedAtIsNull(request.roleId())
                .orElseThrow(() -> new NotFoundException("Role", request.roleId()));

        userRepository.findByEmail(request.email()).ifPresent(existing -> {
            throw new DuplicateException("A user with this email already exists",
                    "email", request.email(), existing.getId());
        });
        userRepository.findByPhone(request.phone()).ifPresent(existing -> {
            throw new DuplicateException("A user with this phone already exists",
                    "phone", request.phone(), existing.getId());
        });

        String rawPassword = request.password() == null || request.password().isBlank()
                ? generateTemporaryPassword()
                : request.password();
        PasswordPolicy.validate(rawPassword);

        User user = new User();
        user.setName(request.name().trim());
        user.setEmail(request.email().trim().toLowerCase());
        user.setPhone(request.phone().trim());
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setRoleId(role.getId());
        user.setBranchId(request.branchId());
        user.setTeamId(request.teamId());
        user.setReportingTo(request.reportingTo());
        user.setEmployeeCode(request.employeeCode());
        user.setMustChangePassword(true);
        user.setPasswordChangedAt(Instant.now());

        User saved = userRepository.save(user);
        auditService.record("User", saved.getId(), AuditLog.Action.CREATE,
                "Created user " + saved.getName() + " with role " + role.getCode());
        log.info("Created user {} ({}) in tenant {}", saved.getId(), role.getCode(), saved.getTenantId());
        return toResponse(saved);
    }

    @Transactional
    public UserResponse update(Long id, UpdateUserRequest request) {
        User user = getEntity(id);
        Role role = roleRepository.findByIdAndDeletedAtIsNull(request.roleId())
                .orElseThrow(() -> new NotFoundException("Role", request.roleId()));

        userRepository.findOtherByEmail(id, request.email()).ifPresent(existing -> {
            throw new DuplicateException("Another user already uses this email",
                    "email", request.email(), existing.getId());
        });
        userRepository.findOtherByPhone(id, request.phone()).ifPresent(existing -> {
            throw new DuplicateException("Another user already uses this phone",
                    "phone", request.phone(), existing.getId());
        });

        Map<String, Object> before = Map.of(
                "name", user.getName(), "email", user.getEmail(),
                "phone", user.getPhone(), "roleId", user.getRoleId());

        boolean roleChanged = !user.getRoleId().equals(role.getId());

        user.setName(request.name().trim());
        user.setEmail(request.email().trim().toLowerCase());
        user.setPhone(request.phone().trim());
        user.setRoleId(role.getId());
        user.setBranchId(request.branchId());
        user.setTeamId(request.teamId());
        user.setReportingTo(request.reportingTo());
        user.setEmployeeCode(request.employeeCode());

        User saved = userRepository.save(user);

        auditService.recordChange("User", id, roleChanged ? AuditLog.Action.ROLE_CHANGE : AuditLog.Action.UPDATE,
                before, Map.of("name", saved.getName(), "email", saved.getEmail(),
                        "phone", saved.getPhone(), "roleId", saved.getRoleId()));

        if (roleChanged) {
            // Permissions live in the access token, so the user must get a new one.
            authService.forceLogoutEverywhere(id, "ROLE_CHANGED");
        }
        return toResponse(saved);
    }

    @Transactional
    public UserResponse updateStatus(Long id, UpdateStatusRequest request) {
        User user = getEntity(id);
        User.Status newStatus = parseStatus(request.status());

        if (user.getId().equals(SecurityUtils.currentUserId()) && newStatus != User.Status.ACTIVE) {
            throw new BusinessRuleException("SELF_DEACTIVATION", "You cannot deactivate your own account");
        }

        user.setStatus(newStatus);
        if (newStatus == User.Status.ACTIVE) {
            user.setLockedUntil(null);
            user.setFailedAttempts(0);
        }
        User saved = userRepository.save(user);

        if (newStatus != User.Status.ACTIVE) {
            authService.forceLogoutEverywhere(id, "STATUS_" + newStatus.name());
        }
        auditService.record("User", id, AuditLog.Action.STATUS_CHANGE,
                "Status set to " + newStatus + (request.reason() == null ? "" : ": " + request.reason()));
        return toResponse(saved);
    }

    @Transactional
    public void unlock(Long id) {
        User user = getEntity(id);
        user.setLockedUntil(null);
        user.setFailedAttempts(0);
        if (user.getStatus() == User.Status.LOCKED) {
            user.setStatus(User.Status.ACTIVE);
        }
        userRepository.save(user);
        auditService.record("User", id, AuditLog.Action.UPDATE, "Account unlocked by admin");
    }

    @Transactional
    public String resetPasswordByAdmin(Long id, ResetUserPasswordRequest request) {
        User user = getEntity(id);
        String rawPassword = request.newPassword() == null || request.newPassword().isBlank()
                ? generateTemporaryPassword()
                : request.newPassword();
        PasswordPolicy.validate(rawPassword);

        user.setPasswordHash(passwordEncoder.encode(rawPassword));
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(request.mustChangeOnNextLogin());
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        authService.forceLogoutEverywhere(id, "ADMIN_PASSWORD_RESET");
        auditService.record("User", id, AuditLog.Action.PASSWORD_RESET, "Password reset by admin");
        return rawPassword;
    }

    @Transactional
    public void softDelete(Long id) {
        User user = getEntity(id);
        if (user.getId().equals(SecurityUtils.currentUserId())) {
            throw new BusinessRuleException("SELF_DELETION", "You cannot delete your own account");
        }
        user.softDelete();
        user.setStatus(User.Status.INACTIVE);
        userRepository.save(user);
        authService.forceLogoutEverywhere(id, "USER_DELETED");
        auditService.record("User", id, AuditLog.Action.DELETE, "User deleted");
    }

    public CurrentUserResponse currentUserDetails(Long userId) {
        User user = getEntity(userId);
        Role role = roleRepository.findByIdAndDeletedAtIsNull(user.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Role " + user.getRoleId() + " is missing"));
        String tenantName = Optional.ofNullable(TenantContext.get())
                .map(tenantService::getById)
                .map(Tenant::getName)
                .orElse(null);

        return new CurrentUserResponse(user.getId(), user.getName(), user.getEmail(), user.getPhone(),
                role.getCode(), role.getName(), role.getDataScope().name(),
                user.getTeamId(), user.getBranchId(), user.getTenantId(), tenantName,
                user.isMustChangePassword(), user.isTwoFactorEnabled(),
                permissionCache.getPermissions(role.getId()));
    }

    public UserResponse toResponse(User user) {
        Role role = roleRepository.findByIdAndDeletedAtIsNull(user.getRoleId()).orElse(null);
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getPhone(),
                user.getRoleId(), role == null ? null : role.getCode(), role == null ? null : role.getName(),
                user.getBranchId(), user.getTeamId(), user.getReportingTo(), user.getEmployeeCode(),
                user.isCurrentlyLocked() ? "LOCKED" : user.getStatus().name(),
                user.isTwoFactorEnabled(), user.isMustChangePassword(),
                user.getLastLoginAt(), user.getCreatedAt());
    }

    private String roleCodeOf(Long roleId) {
        return roleRepository.findByIdAndDeletedAtIsNull(roleId).map(Role::getCode).orElse(null);
    }

    private User.Status parseStatus(String raw) {
        try {
            return User.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_STATUS", "Status must be ACTIVE, INACTIVE or LOCKED");
        }
    }

    /** Temporary password that satisfies the policy; the user must change it at first login. */
    private String generateTemporaryPassword() {
        String upper = "ABCDEFGHJKLMNPQRSTUVWXYZ";
        String lower = "abcdefghijkmnopqrstuvwxyz";
        String digits = "23456789";
        String special = "@#$%&*";
        java.security.SecureRandom random = new java.security.SecureRandom();
        StringBuilder password = new StringBuilder();
        password.append(upper.charAt(random.nextInt(upper.length())));
        password.append(lower.charAt(random.nextInt(lower.length())));
        password.append(digits.charAt(random.nextInt(digits.length())));
        password.append(special.charAt(random.nextInt(special.length())));
        String pool = upper + lower + digits;
        for (int index = 0; index < 8; index++) {
            password.append(pool.charAt(random.nextInt(pool.length())));
        }
        return password.toString();
    }

    public UserPrincipal principalOf(Long userId) {
        return authService.currentPrincipal(userId);
    }
}
