package com.agency.crm.common.security;

import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.Optional;

/** Static access to the current caller. Services use this instead of passing ids around. */
public final class SecurityUtils {

    private SecurityUtils() {
    }

    public static Optional<UserPrincipal> currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof UserPrincipal principal)) {
            return Optional.empty();
        }
        return Optional.of(principal);
    }

    public static UserPrincipal requireUser() {
        return currentUser().orElseThrow(
                () -> new AccessDeniedDataScopeException("Not authenticated"));
    }

    public static Long currentUserId() {
        return currentUser().map(UserPrincipal::getId).orElse(null);
    }

    public static Long requireUserId() {
        return requireUser().getId();
    }

    public static DataScope currentScope() {
        return currentUser().map(UserPrincipal::getDataScope).orElse(DataScope.OWN);
    }

    public static boolean hasPermission(String code) {
        return currentUser().map(principal -> principal.hasPermission(code)).orElse(false);
    }

    public static boolean isAdmin() {
        return currentUser().map(UserPrincipal::isAdmin).orElse(false);
    }

    /** Throws 403 unless the caller holds the permission. */
    public static void requirePermission(String code) {
        if (!hasPermission(code)) {
            throw new AccessDeniedDataScopeException("Missing permission: " + code);
        }
    }
}
