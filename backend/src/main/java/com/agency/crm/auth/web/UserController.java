package com.agency.crm.auth.web;

import com.agency.crm.auth.dto.AuthDtos.SessionResponse;
import com.agency.crm.auth.dto.UserDtos.CreateUserRequest;
import com.agency.crm.auth.dto.UserDtos.ResetUserPasswordRequest;
import com.agency.crm.auth.dto.UserDtos.UpdateStatusRequest;
import com.agency.crm.auth.dto.UserDtos.UpdateUserRequest;
import com.agency.crm.auth.dto.UserDtos.UserResponse;
import com.agency.crm.auth.dto.UserDtos.UserSummary;
import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.service.SessionService;
import com.agency.crm.auth.service.TwoFactorService;
import com.agency.crm.auth.service.UserService;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.BulkResult;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
@Tag(name = "Users", description = "User administration")
public class UserController {

    private final UserService userService;
    private final SessionService sessionService;
    private final TwoFactorService twoFactorService;

    @GetMapping
    @PreAuthorize("hasAuthority('USER_VIEW')")
    @Operation(summary = "List users with search and filters")
    public PageResponse<UserResponse> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long roleId,
            @RequestParam(required = false) Long branchId,
            @RequestParam(required = false) Long teamId,
            @RequestParam(required = false) User.Status status,
            @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        Page<User> page = userService.search(query, roleId, branchId, teamId, status, pageable);
        return PageResponse.of(page, userService::toResponse);
    }

    @GetMapping("/assignable")
    @PreAuthorize("hasAuthority('USER_VIEW') or hasAuthority('LEAD_ASSIGN')")
    @Operation(summary = "Active users for assignment dropdowns")
    public List<UserSummary> assignable(@RequestParam(required = false) Long teamId) {
        return userService.listAssignableUsers(teamId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_VIEW')")
    public UserResponse get(@PathVariable Long id) {
        return userService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_CREATE')")
    @Operation(summary = "Create a user")
    public UserResponse create(@Valid @RequestBody CreateUserRequest request) {
        return userService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Update a user. A role change signs the user out of all devices.")
    public UserResponse update(@PathVariable Long id, @Valid @RequestBody UpdateUserRequest request) {
        return userService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Activate, deactivate or lock a user")
    public UserResponse updateStatus(@PathVariable Long id, @Valid @RequestBody UpdateStatusRequest request) {
        return userService.updateStatus(id, request);
    }

    @PatchMapping("/bulk/status")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    public BulkResult bulkStatus(@Valid @RequestBody BulkStatusRequest request) {
        if (request.status() != User.Status.ACTIVE && request.status() != User.Status.INACTIVE) {
            throw new BusinessRuleException("BULK_USER_STATUS", "Select Active or Inactive");
        }
        var update = new UpdateStatusRequest(request.status().name(), request.reason());
        return BulkResult.apply(request.ids(), id -> userService.updateStatus(id, update));
    }

    public record BulkStatusRequest(@NotNull @Size(min = 1, max = 50) List<@NotNull @Positive Long> ids,
                                    @NotNull User.Status status, @Size(max = 200) String reason) {}

    @PostMapping("/{id}/unlock")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Clear a lock from failed login attempts")
    public ActionResponse unlock(@PathVariable Long id) {
        userService.unlock(id);
        return ActionResponse.ok("Account unlocked");
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Set a new password for a user",
            description = "Returns the generated password once so the admin can hand it over.")
    public Map<String, String> resetPassword(@PathVariable Long id,
                                             @Valid @RequestBody ResetUserPasswordRequest request) {
        String password = userService.resetPasswordByAdmin(id, request);
        return Map.of("temporaryPassword", password);
    }

    @PostMapping("/{id}/reset-2fa")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Clear 2FA for a user who lost their phone")
    public ActionResponse resetTwoFactor(@PathVariable Long id) {
        twoFactorService.resetByAdmin(id);
        return ActionResponse.ok("Two-factor authentication cleared");
    }

    @GetMapping("/{id}/sessions")
    @PreAuthorize("hasAuthority('USER_VIEW')")
    @Operation(summary = "Sessions and devices for a user")
    public List<SessionResponse> sessions(@PathVariable Long id) {
        return sessionService.listUserSessions(id);
    }

    @DeleteMapping("/sessions/{sessionId}")
    @PreAuthorize("hasAuthority('USER_EDIT')")
    @Operation(summary = "Force a device to sign out")
    public ActionResponse revokeSession(@PathVariable Long sessionId) {
        sessionService.revokeSessionAsAdmin(sessionId);
        return ActionResponse.ok("Device signed out");
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('USER_DELETE')")
    @Operation(summary = "Soft delete a user")
    public ActionResponse delete(@PathVariable Long id) {
        userService.softDelete(id);
        return ActionResponse.ok("User deleted");
    }
}
