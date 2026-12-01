package com.agency.crm.auth.web;

import com.agency.crm.auth.dto.UserDtos.LoginAttemptResponse;
import com.agency.crm.auth.dto.UserDtos.PermissionResponse;
import com.agency.crm.auth.dto.UserDtos.RoleResponse;
import com.agency.crm.auth.dto.UserDtos.SaveRoleRequest;
import com.agency.crm.auth.entity.LoginAttempt;
import com.agency.crm.auth.repository.LoginAttemptRepository;
import com.agency.crm.auth.service.RoleService;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Roles & permissions", description = "RBAC administration")
public class RoleController {

    private final RoleService roleService;
    private final LoginAttemptRepository loginAttemptRepository;

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('ROLE_VIEW')")
    @Operation(summary = "List roles with user counts and permissions")
    public List<RoleResponse> listRoles() {
        return roleService.listRoles();
    }

    @GetMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('ROLE_VIEW')")
    public RoleResponse getRole(@PathVariable Long id) {
        return roleService.get(id);
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ROLE_CREATE')")
    public RoleResponse createRole(@Valid @RequestBody SaveRoleRequest request) {
        return roleService.create(request);
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('ROLE_EDIT')")
    @Operation(summary = "Update a role and its permission matrix")
    public RoleResponse updateRole(@PathVariable Long id, @Valid @RequestBody SaveRoleRequest request) {
        return roleService.update(id, request);
    }

    @DeleteMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('ROLE_DELETE')")
    public ActionResponse deleteRole(@PathVariable Long id) {
        roleService.delete(id);
        return ActionResponse.ok("Role deleted");
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('ROLE_VIEW')")
    @Operation(summary = "Full permission catalog for the matrix screen")
    public List<PermissionResponse> listPermissions() {
        return roleService.listPermissions();
    }

    @GetMapping("/login-attempts")
    @PreAuthorize("hasAuthority('AUDIT_VIEW')")
    @Operation(summary = "Login attempts and locked accounts")
    public PageResponse<LoginAttemptResponse> loginAttempts(
            @RequestParam(required = false) String identifier,
            @RequestParam(defaultValue = "false") boolean failedOnly,
            @PageableDefault(size = 25) Pageable pageable) {
        var page = identifier != null && !identifier.isBlank()
                ? loginAttemptRepository.findByIdentifierIgnoreCaseOrderByAttemptedAtDesc(identifier, pageable)
                : failedOnly
                    ? loginAttemptRepository.findBySuccessfulFalseOrderByAttemptedAtDesc(pageable)
                    : loginAttemptRepository.findByOrderByAttemptedAtDesc(pageable);
        return PageResponse.of(page, this::toResponse);
    }

    private LoginAttemptResponse toResponse(LoginAttempt attempt) {
        return new LoginAttemptResponse(attempt.getId(), attempt.getIdentifier(), attempt.getUserId(),
                attempt.isSuccessful(), attempt.getFailureCode(), attempt.getIpAddress(),
                attempt.getAttemptedAt());
    }
}
