package com.agency.crm.auth.dto;

import com.agency.crm.common.security.UserPrincipal;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Request and response shapes for the auth endpoints. */
public final class AuthDtos {

    private AuthDtos() {
    }

    public record LoginRequest(
            @NotBlank(message = "Email or phone is required")
            @Size(max = 150)
            String identifier,

            @NotBlank(message = "Password is required")
            @Size(min = 8, max = 72, message = "Password must be 8 to 72 characters")
            String password,

            @Size(max = 120)
            String deviceId,

            boolean rememberMe
    ) {
    }

    public record TokenPair(
            String accessToken,
            Instant accessTokenExpiresAt,
            String refreshToken,
            Instant refreshTokenExpiresAt
    ) {
    }

    public record CurrentUserResponse(
            Long id,
            String name,
            String email,
            String phone,
            String roleCode,
            String roleName,
            String dataScope,
            Long teamId,
            Long branchId,
            Long tenantId,
            String tenantName,
            boolean mustChangePassword,
            boolean twoFactorEnabled,
            Set<String> permissions
    ) {
    }

    /**
     * Either tokens, or a 2FA challenge. The access token is meant to be kept in
     * memory by the client; the refresh token travels as an HttpOnly cookie
     * (blueprint 7.1).
     */
    public record LoginResponse(
            boolean twoFactorRequired,
            String challengeToken,
            String accessToken,
            Instant accessTokenExpiresAt,
            String refreshToken,
            Instant refreshTokenExpiresAt,
            Long userId,
            String name,
            String roleCode,
            String dataScope,
            boolean mustChangePassword,
            Set<String> permissions
    ) {
        public static LoginResponse twoFactorRequired(String challengeToken) {
            return new LoginResponse(true, challengeToken, null, null, null, null,
                    null, null, null, null, false, null);
        }

        public static LoginResponse success(TokenPair tokens, UserPrincipal principal) {
            return new LoginResponse(false, null,
                    tokens.accessToken(), tokens.accessTokenExpiresAt(),
                    tokens.refreshToken(), tokens.refreshTokenExpiresAt(),
                    principal.getId(), principal.getName(), principal.getRoleCode(),
                    principal.getDataScope().name(), principal.isMustChangePassword(),
                    principal.getPermissions());
        }

        /** Same payload without the refresh token, for responses that set it as a cookie. */
        public LoginResponse withoutRefreshToken() {
            return new LoginResponse(twoFactorRequired, challengeToken, accessToken, accessTokenExpiresAt,
                    null, refreshTokenExpiresAt, userId, name, roleCode, dataScope,
                    mustChangePassword, permissions);
        }
    }

    public record TwoFactorVerifyRequest(
            @NotBlank String challengeToken,
            @NotBlank @Pattern(regexp = "^(?:[0-9]{6}|[A-Za-z2-7]{8})$",
                    message = "Enter a 6-digit authenticator code or an 8-character backup code") String code,
            @Size(max = 120) String deviceId
    ) {
    }

    public record TwoFactorSetupResponse(
            String secret,
            String otpAuthUri,
            List<String> backupCodes
    ) {
    }

    public record TwoFactorEnableRequest(
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "Enter the 6 digit code") String code
    ) {
    }

    public record ForgotPasswordRequest(
            @NotBlank @Size(max = 150) String identifier
    ) {
    }

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 72) String newPassword
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72) String newPassword
    ) {
    }

    public record SessionResponse(
            Long id,
            String ipAddress,
            String userAgent,
            Instant issuedAt,
            Instant lastActiveAt,
            Instant expiresAt,
            boolean current
    ) {
    }
}
