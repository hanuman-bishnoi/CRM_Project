package com.agency.crm.auth.web;

import com.agency.crm.auth.dto.AuthDtos.ChangePasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.CurrentUserResponse;
import com.agency.crm.auth.dto.AuthDtos.ForgotPasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.LoginRequest;
import com.agency.crm.auth.dto.AuthDtos.LoginResponse;
import com.agency.crm.auth.dto.AuthDtos.ResetPasswordRequest;
import com.agency.crm.auth.dto.AuthDtos.SessionResponse;
import com.agency.crm.auth.dto.AuthDtos.TokenPair;
import com.agency.crm.auth.dto.AuthDtos.TwoFactorEnableRequest;
import com.agency.crm.auth.dto.AuthDtos.TwoFactorSetupResponse;
import com.agency.crm.auth.dto.AuthDtos.TwoFactorVerifyRequest;
import com.agency.crm.auth.service.AuthService;
import com.agency.crm.auth.service.SessionService;
import com.agency.crm.auth.service.TwoFactorService;
import com.agency.crm.auth.service.UserService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.web.ActionResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
@Tag(name = "Auth", description = "Login, tokens, password and 2FA")
public class AuthController {

    private final AuthService authService;
    private final UserService userService;
    private final SessionService sessionService;
    private final TwoFactorService twoFactorService;
    private final RefreshCookieFactory refreshCookieFactory;

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Sign in with email or phone",
            description = "Send X-Tenant when the deployment serves several clients. "
                    + "Returns the access token in the body and sets the refresh token as an HttpOnly cookie.")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request,
                                               HttpServletRequest httpRequest) {
        LoginResponse response = authService.login(request, clientIp(httpRequest),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));
        return withRefreshCookie(response);
    }

    @PostMapping("/2fa/verify")
    @SecurityRequirements
    @Operation(summary = "Complete login with a 6 digit authenticator code")
    public ResponseEntity<LoginResponse> verifyTwoFactor(@Valid @RequestBody TwoFactorVerifyRequest request,
                                                          HttpServletRequest httpRequest) {
        LoginResponse response = authService.verifyTwoFactor(request, clientIp(httpRequest),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));
        return withRefreshCookie(response);
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Rotate the refresh token and get a new access token")
    public ResponseEntity<TokenPair> refresh(
            @CookieValue(name = "${crm.security.cookie.refresh-name:crm_rt}", required = false) String cookieToken,
            @RequestBody(required = false) Map<String, String> body,
            HttpServletRequest httpRequest) {
        String refreshToken = cookieToken != null ? cookieToken
                : body == null ? null : body.get("refreshToken");
        TokenPair tokens = authService.refresh(refreshToken, clientIp(httpRequest),
                httpRequest.getHeader(HttpHeaders.USER_AGENT));

        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookieFactory
                        .create(tokens.refreshToken(), tokens.refreshTokenExpiresAt()).toString())
                .body(new TokenPair(tokens.accessToken(), tokens.accessTokenExpiresAt(),
                        null, tokens.refreshTokenExpiresAt()));
    }

    @PostMapping("/logout")
    @SecurityRequirements
    @Operation(summary = "Sign out: blacklists this access token and drops the refresh token")
    public ResponseEntity<ActionResponse> logout(
            @CookieValue(name = "${crm.security.cookie.refresh-name:crm_rt}", required = false) String cookieToken,
            HttpServletRequest httpRequest) {
        String accessToken = bearerToken(httpRequest);
        authService.logout(accessToken, cookieToken);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookieFactory.clear().toString())
                .body(ActionResponse.ok("Signed out"));
    }

    @PostMapping("/forgot-password")
    @SecurityRequirements
    @Operation(summary = "Request a password reset link",
            description = "Always reports success so email addresses cannot be probed.")
    public ActionResponse forgotPassword(@Valid @RequestBody ForgotPasswordRequest request,
                                         HttpServletRequest httpRequest) {
        authService.requestPasswordReset(request, clientIp(httpRequest));
        return ActionResponse.ok("If that account exists, a reset link has been sent");
    }

    @PostMapping("/reset-password")
    @SecurityRequirements
    @Operation(summary = "Set a new password using a reset token")
    public ActionResponse resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authService.resetPassword(request);
        return ActionResponse.ok("Password updated. Please sign in.");
    }

    @PostMapping("/change-password")
    @Operation(summary = "Change your own password")
    public ActionResponse changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        authService.changePassword(SecurityUtils.requireUserId(), request);
        return ActionResponse.ok("Password changed. Please sign in again.");
    }

    @GetMapping("/me")
    @Operation(summary = "Who am I: profile, role, scope and permissions")
    public CurrentUserResponse me() {
        return userService.currentUserDetails(SecurityUtils.requireUserId());
    }

    @GetMapping("/sessions")
    @Operation(summary = "My active sessions and devices")
    public List<SessionResponse> sessions() {
        return sessionService.listMySessions(SecurityUtils.requireUserId(),
                SecurityUtils.requireUser().getTokenId());
    }

    @DeleteMapping("/sessions/{sessionId}")
    @Operation(summary = "Sign out one other device")
    public ActionResponse revokeSession(@PathVariable Long sessionId) {
        sessionService.revokeMySession(SecurityUtils.requireUserId(), sessionId);
        return ActionResponse.ok("That device has been signed out");
    }

    @DeleteMapping("/sessions")
    @Operation(summary = "Sign out everywhere")
    public ActionResponse revokeAllSessions() {
        int revoked = authService.forceLogoutEverywhere(SecurityUtils.requireUserId(), "USER_REQUEST");
        return ActionResponse.ok(revoked + " session(s) signed out");
    }

    @PostMapping("/2fa/setup")
    @Operation(summary = "Start 2FA setup: returns the secret, QR URI and backup codes")
    public TwoFactorSetupResponse setupTwoFactor() {
        return twoFactorService.startSetup(SecurityUtils.requireUserId());
    }

    @PostMapping("/2fa/enable")
    @Operation(summary = "Confirm 2FA with the first code from the authenticator app")
    public ActionResponse enableTwoFactor(@Valid @RequestBody TwoFactorEnableRequest request) {
        twoFactorService.enable(SecurityUtils.requireUserId(), request.code());
        return ActionResponse.ok("Two-factor authentication is on");
    }

    @PostMapping("/2fa/disable")
    @Operation(summary = "Turn 2FA off (requires the current code)")
    public ActionResponse disableTwoFactor(@Valid @RequestBody TwoFactorEnableRequest request) {
        twoFactorService.disable(SecurityUtils.requireUserId(), request.code());
        return ActionResponse.ok("Two-factor authentication is off");
    }

    // ------------------------------------------------------------- helpers

    private ResponseEntity<LoginResponse> withRefreshCookie(LoginResponse response) {
        if (response.twoFactorRequired() || response.refreshToken() == null) {
            return ResponseEntity.ok(response);
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookieFactory
                        .create(response.refreshToken(), response.refreshTokenExpiresAt()).toString())
                .body(response.withoutRefreshToken());
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String bearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        return header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
    }
}
