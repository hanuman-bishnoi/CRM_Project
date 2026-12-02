package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.AuthDtos.ChangePasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.ForgotPasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.LoginRequest;
import com.agency.crm.auth.dto.AuthDtos.LoginResponse;
import com.agency.crm.auth.dto.AuthDtos.ResetPasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.TokenPair;
import com.agency.crm.auth.dto.AuthDtos.TwoFactorVerifyRequest;
import com.agency.crm.auth.entity.LoginAttempt;
import com.agency.crm.auth.entity.PasswordResetToken;
import com.agency.crm.auth.entity.Role;
import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.entity.UserSession;
import com.agency.crm.auth.repository.LoginAttemptRepository;
import com.agency.crm.auth.repository.PasswordResetTokenRepository;
import com.agency.crm.auth.repository.RoleRepository;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.auth.repository.UserSessionRepository;
import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.crypto.CryptoService;
import com.agency.crm.common.exception.ApiException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.redis.RedisKeys;
import com.agency.crm.common.security.JwtService;
import com.agency.crm.common.security.PermissionCache;
import com.agency.crm.common.security.RateLimiter;
import com.agency.crm.common.security.TokenStore;
import com.agency.crm.common.security.UserPrincipal;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

/**
 * Login, refresh, logout, password reset and 2FA (blueprint module 1 and 7.1).
 *
 * <p>Behaviour that the blueprint calls out explicitly:
 * <ul>
 *   <li>5 wrong passwords lock the account for 15 minutes</li>
 *   <li>after logout the old access token returns 401 (Redis blacklist)</li>
 *   <li>refresh tokens rotate: the old id stops working immediately</li>
 *   <li>login works with either email or phone</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserSessionRepository sessionRepository;
    private final LoginAttemptRepository loginAttemptRepository;
    private final PasswordResetTokenRepository resetTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TokenStore tokenStore;
    private final PermissionCache permissionCache;
    private final RateLimiter rateLimiter;
    private final CryptoService cryptoService;
    private final TotpService totpService;
    private final AuditService auditService;
    private final CrmProperties properties;
    private final org.springframework.context.ApplicationEventPublisher events;

    // ------------------------------------------------------------------ login

    // Rejected sign-ins still need their attempt records and lockout updates committed.
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request, String ip, String userAgent) {
        if (!rateLimiter.allowLogin(ip == null ? "unknown" : ip)) {
            recordAttempt(request.identifier(), null, "RATE_LIMITED", ip, userAgent);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "Too many login attempts from this network. Try again later.");
        }

        User user = userRepository.findByEmailOrPhoneForLogin(request.identifier().trim())
                .orElseThrow(() -> {
                    recordAttempt(request.identifier(), null, "BAD_CREDENTIALS", ip, userAgent);
                    return invalidCredentials();
                });

        if (user.isCurrentlyLocked()) {
            recordAttempt(request.identifier(), user.getId(), "ACCOUNT_LOCKED", ip, userAgent);
            long minutes = user.getLockedUntil() == null ? properties.getSecurity().getLogin().getLockMinutes()
                    : Math.max(1, Duration.between(Instant.now(), user.getLockedUntil()).toMinutes());
            throw new ApiException(HttpStatus.LOCKED, "ACCOUNT_LOCKED",
                    "Account is locked. Try again in " + minutes + " minutes.");
        }

        if (user.getStatus() != User.Status.ACTIVE || user.isDeleted()) {
            recordAttempt(request.identifier(), user.getId(), "INACTIVE", ip, userAgent);
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE",
                    "This account is not active. Contact your administrator.");
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            registerFailedAttempt(user, request.identifier(), ip, userAgent);
            throw invalidCredentials();
        }

        if (user.isTwoFactorEnabled()) {
            recordAttempt(request.identifier(), user.getId(), "TWO_FACTOR_REQUIRED", ip, userAgent);
            String challenge = totpService.issueChallenge(user.getId());
            return LoginResponse.twoFactorRequired(challenge);
        }

        return completeLogin(user, request.deviceId(), ip, userAgent);
    }

    @Transactional
    public LoginResponse verifyTwoFactor(TwoFactorVerifyRequest request, String ip, String userAgent) {
        Long userId = totpService.consumeChallenge(request.challengeToken())
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "CHALLENGE_INVALID",
                        "This verification step expired. Please log in again."));

        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));

        if (!totpService.verifyCode(user, request.code())) {
            recordAttempt(user.getEmail(), user.getId(), "TWO_FACTOR_FAILED", ip, userAgent);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "TWO_FACTOR_FAILED",
                    "That code is not valid. Check your authenticator app.");
        }

        return completeLogin(user, request.deviceId(), ip, userAgent);
    }

    private LoginResponse completeLogin(User user, String deviceId, String ip, String userAgent) {
        Role role = roleRepository.findByIdAndDeletedAtIsNull(user.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Role " + user.getRoleId() + " is missing"));
        Set<String> permissions = permissionCache.getPermissions(role.getId());

        UserPrincipal principal = UserPrincipal.builder()
                .id(user.getId())
                .tenantId(user.getTenantId())
                .name(user.getName())
                .email(user.getEmail())
                .roleId(role.getId())
                .roleCode(role.getCode())
                .dataScope(role.getDataScope())
                .teamId(user.getTeamId())
                .branchId(user.getBranchId())
                .permissions(permissions)
                .mustChangePassword(user.isMustChangePassword())
                .build();

        JwtService.AccessToken access = jwtService.issueAccessToken(principal);
        JwtService.RefreshToken refresh = jwtService.issueRefreshToken(user.getId(), user.getTenantId());

        tokenStore.storeRefreshToken(user.getId(), refresh.tokenId(), RedisKeys.REFRESH_TTL);
        persistSession(user, refresh, ip, userAgent);

        userRepository.markSuccessfulLogin(user.getId(), Instant.now());
        recordAttempt(user.getEmail(), user.getId(), null, ip, userAgent);
        auditService.record("User", user.getId(), AuditLog.Action.LOGIN, "Signed in");

        return LoginResponse.success(
                new TokenPair(access.token(), access.expiresAt(), refresh.token(), refresh.expiresAt()),
                principal);
    }

    private void persistSession(User user, JwtService.RefreshToken refresh, String ip, String userAgent) {
        UserSession session = new UserSession();
        session.setUserId(user.getId());
        session.setTokenId(refresh.tokenId());
        session.setIpAddress(ip);
        session.setUserAgent(userAgent == null ? null
                : userAgent.substring(0, Math.min(userAgent.length(), 400)));
        session.setExpiresAt(refresh.expiresAt());
        sessionRepository.save(session);
    }

    private void registerFailedAttempt(User user, String identifier, String ip, String userAgent) {
        int maxAttempts = properties.getSecurity().getLogin().getMaxFailedAttempts();
        int attempts = user.getFailedAttempts() + 1;

        if (attempts >= maxAttempts) {
            Instant until = Instant.now().plus(
                    Duration.ofMinutes(properties.getSecurity().getLogin().getLockMinutes()));
            userRepository.lockUntil(user.getId(), until);
            recordAttempt(identifier, user.getId(), "ACCOUNT_LOCKED", ip, userAgent);
            auditService.record("User", user.getId(), AuditLog.Action.LOGIN_FAILED,
                    "Account locked after " + attempts + " failed attempts");
            log.warn("Account {} locked until {} after {} failed attempts", user.getId(), until, attempts);
        } else {
            userRepository.incrementFailedAttempts(user.getId());
            recordAttempt(identifier, user.getId(), "BAD_CREDENTIALS", ip, userAgent);
        }
    }

    private ApiException invalidCredentials() {
        // Same message whether the user exists or not, so accounts cannot be enumerated.
        return new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", "Invalid email/phone or password");
    }

    private void recordAttempt(String identifier, Long userId, String failureCode, String ip, String userAgent) {
        String trimmedAgent = userAgent == null ? null
                : userAgent.substring(0, Math.min(userAgent.length(), 400));
        LoginAttempt attempt = failureCode == null
                ? LoginAttempt.success(identifier, userId, ip, trimmedAgent)
                : LoginAttempt.failure(identifier, userId, failureCode, ip, trimmedAgent);
        loginAttemptRepository.save(attempt);
    }

    // ---------------------------------------------------------------- refresh

    @Transactional
    public TokenPair refresh(String refreshToken, String ip, String userAgent) {
        Claims claims = jwtService.parse(refreshToken, JwtService.TYPE_REFRESH)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID",
                        "Session expired. Please log in again."));

        Long userId = Long.parseLong(claims.getSubject());
        String oldTokenId = claims.getId();

        if (!tokenStore.isRefreshTokenValid(userId, oldTokenId)) {
            // Either already rotated, revoked, or replayed by an attacker.
            log.warn("Refresh token {} for user {} is not in the store; revoking all sessions", oldTokenId, userId);
            tokenStore.revokeAllRefreshTokens(userId);
            sessionRepository.revokeAllForUser(userId, Instant.now(), "REFRESH_REPLAY");
            throw new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID",
                    "Session expired. Please log in again.");
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.UNAUTHORIZED, "REFRESH_INVALID",
                        "Session expired. Please log in again."));
        if (!user.canLogIn()) {
            tokenStore.revokeAllRefreshTokens(userId);
            throw new ApiException(HttpStatus.FORBIDDEN, "ACCOUNT_INACTIVE", "This account is no longer active");
        }

        Role role = roleRepository.findByIdAndDeletedAtIsNull(user.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Role " + user.getRoleId() + " is missing"));

        UserPrincipal principal = UserPrincipal.builder()
                .id(user.getId())
                .tenantId(user.getTenantId())
                .name(user.getName())
                .email(user.getEmail())
                .roleId(role.getId())
                .roleCode(role.getCode())
                .dataScope(role.getDataScope())
                .teamId(user.getTeamId())
                .branchId(user.getBranchId())
                .permissions(permissionCache.getPermissions(role.getId()))
                .mustChangePassword(user.isMustChangePassword())
                .build();

        // Rotation: new id stored, old id dropped.
        JwtService.AccessToken access = jwtService.issueAccessToken(principal);
        JwtService.RefreshToken rotated = jwtService.issueRefreshToken(user.getId(), user.getTenantId());
        tokenStore.storeRefreshToken(user.getId(), rotated.tokenId(), RedisKeys.REFRESH_TTL);
        tokenStore.revokeRefreshToken(user.getId(), oldTokenId);

        sessionRepository.revokeByTokenId(oldTokenId, Instant.now(), "ROTATED");
        persistSession(user, rotated, ip, userAgent);

        return new TokenPair(access.token(), access.expiresAt(), rotated.token(), rotated.expiresAt());
    }

    // ----------------------------------------------------------------- logout

    @Transactional
    public void logout(String accessToken, String refreshToken) {
        if (accessToken != null) {
            jwtService.parse(accessToken, JwtService.TYPE_ACCESS).ifPresent(claims -> {
                tokenStore.blacklistAccessToken(claims.getId(), jwtService.remainingValidity(claims));
                auditService.record("User", Long.parseLong(claims.getSubject()),
                        AuditLog.Action.LOGOUT, "Signed out");
            });
        }
        if (refreshToken != null) {
            jwtService.parse(refreshToken, JwtService.TYPE_REFRESH).ifPresent(claims -> {
                Long userId = Long.parseLong(claims.getSubject());
                tokenStore.revokeRefreshToken(userId, claims.getId());
                sessionRepository.revokeByTokenId(claims.getId(), Instant.now(), "LOGOUT");
            });
        }
    }

    /** Admin or self action: kill every session for a user. */
    @Transactional
    public int forceLogoutEverywhere(Long userId, String reason) {
        int revoked = tokenStore.revokeAllRefreshTokens(userId);
        sessionRepository.revokeAllForUser(userId, Instant.now(), reason);
        auditService.record("User", userId, AuditLog.Action.FORCE_LOGOUT, reason);
        return revoked;
    }

    // ------------------------------------------------------------- passwords

    /**
     * Always reports success, so the endpoint cannot be used to discover which
     * emails exist. The reset link is returned only in the response of a
     * dev/staging build via the returned token (production delivers it by mail
     * once a mail sender is configured).
     */
    @Transactional
    public Optional<String> requestPasswordReset(ForgotPasswordRequest request, String ip) {
        Optional<User> maybeUser = userRepository.findByEmailOrPhone(request.identifier().trim());
        if (maybeUser.isEmpty()) {
            log.info("Password reset requested for unknown identifier");
            return Optional.empty();
        }
        User user = maybeUser.get();

        resetTokenRepository.invalidateAllForUser(user.getId(), Instant.now());

        String rawToken = cryptoService.randomToken(32);
        PasswordResetToken token = new PasswordResetToken();
        token.setUserId(user.getId());
        token.setTokenHash(cryptoService.sha256Hex(rawToken));
        token.setExpiresAt(Instant.now().plus(Duration.ofMinutes(30)));
        token.setIpAddress(ip);
        resetTokenRepository.save(token);

        auditService.record("User", user.getId(), AuditLog.Action.PASSWORD_RESET,
                "Password reset link requested");
        events.publishEvent(new PasswordResetRequested(user.getId(), user.getEmail(), rawToken));
        return Optional.of(rawToken);
    }

    record PasswordResetRequested(Long userId, String email, String token) {}

    @Transactional
    public void resetPassword(ResetPasswordRequest request) {
        String hash = cryptoService.sha256Hex(request.token());
        PasswordResetToken token = resetTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, "RESET_TOKEN_INVALID",
                        "This reset link is not valid"));

        if (!token.isUsable()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "RESET_TOKEN_EXPIRED",
                    "This reset link has expired. Request a new one.");
        }

        User user = userRepository.findByIdAndDeletedAtIsNull(token.getUserId())
                .orElseThrow(() -> new NotFoundException("User", token.getUserId()));

        PasswordPolicy.validate(request.newPassword());
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(false);
        user.setFailedAttempts(0);
        user.setLockedUntil(null);
        userRepository.save(user);

        token.setUsedAt(Instant.now());
        resetTokenRepository.save(token);

        forceLogoutEverywhere(user.getId(), "PASSWORD_RESET");
        auditService.record("User", user.getId(), AuditLog.Action.PASSWORD_RESET, "Password reset completed");
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));

        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CURRENT_PASSWORD_WRONG",
                    "Current password is not correct");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("PASSWORD_REUSED", "New password must be different from the current one");
        }
        PasswordPolicy.validate(request.newPassword());

        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        user.setPasswordChangedAt(Instant.now());
        user.setMustChangePassword(false);
        userRepository.save(user);

        forceLogoutEverywhere(userId, "PASSWORD_CHANGED");
        auditService.record("User", userId, AuditLog.Action.PASSWORD_CHANGE, "Password changed");
    }

    @Transactional(readOnly = true)
    public UserPrincipal currentPrincipal(Long userId) {
        User user = userRepository.findByIdAndDeletedAtIsNull(userId)
                .orElseThrow(() -> new NotFoundException("User", userId));
        Role role = roleRepository.findByIdAndDeletedAtIsNull(user.getRoleId())
                .orElseThrow(() -> new IllegalStateException("Role " + user.getRoleId() + " is missing"));
        return UserPrincipal.builder()
                .id(user.getId())
                .tenantId(user.getTenantId())
                .name(user.getName())
                .email(user.getEmail())
                .roleId(role.getId())
                .roleCode(role.getCode())
                .dataScope(role.getDataScope())
                .teamId(user.getTeamId())
                .branchId(user.getBranchId())
                .permissions(permissionCache.getPermissions(role.getId()))
                .mustChangePassword(user.isMustChangePassword())
                .build();
    }

    /** Lets the login endpoint work before a tenant is bound by the filter. */
    public void bindTenantForLogin(Long tenantId) {
        TenantContext.set(tenantId);
    }
}
