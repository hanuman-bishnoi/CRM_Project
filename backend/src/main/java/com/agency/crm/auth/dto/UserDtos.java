package com.agency.crm.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

public final class UserDtos {

    private UserDtos() {
    }

    /** Indian mobile format from blueprint 8.1. */
    public static final String PHONE_REGEX = "^[6-9]\\d{9}$";

    public record CreateUserRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Invalid mobile number") String phone,
            @NotNull Long roleId,
            Long branchId,
            Long teamId,
            Long reportingTo,
            @Size(max = 40) String employeeCode,
            @Size(min = 8, max = 72) String password,
            boolean sendCredentials
    ) {
    }

    public record UpdateUserRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Invalid mobile number") String phone,
            @NotNull Long roleId,
            Long branchId,
            Long teamId,
            Long reportingTo,
            @Size(max = 40) String employeeCode
    ) {
    }

    public record UserResponse(
            Long id,
            String name,
            String email,
            String phone,
            Long roleId,
            String roleCode,
            String roleName,
            Long branchId,
            Long teamId,
            Long reportingTo,
            String employeeCode,
            String status,
            boolean twoFactorEnabled,
            boolean mustChangePassword,
            Instant lastLoginAt,
            Instant createdAt
    ) {
    }

    public record UserSummary(Long id, String name, String roleCode, String status) {
    }

    public record UpdateStatusRequest(
            @NotNull String status,
            @Size(max = 200) String reason
    ) {
    }

    public record ResetUserPasswordRequest(
            @Size(min = 8, max = 72) String newPassword,
            boolean mustChangeOnNextLogin
    ) {
    }

    public record RoleResponse(
            Long id,
            String code,
            String name,
            String description,
            String dataScope,
            boolean system,
            int rankOrder,
            long userCount,
            List<String> permissions
    ) {
    }

    public record SaveRoleRequest(
            @NotBlank @Size(max = 50) String code,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 300) String description,
            @NotBlank String dataScope,
            List<String> permissions
    ) {
    }

    public record PermissionResponse(Long id, String code, String module, String action, String description) {
    }

    public record LoginAttemptResponse(
            Long id,
            String identifier,
            Long userId,
            boolean successful,
            String failureCode,
            String ipAddress,
            Instant attemptedAt
    ) {
    }
}
