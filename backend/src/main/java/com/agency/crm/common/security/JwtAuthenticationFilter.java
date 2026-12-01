package com.agency.crm.common.security;

import com.agency.crm.common.tenant.TenantContext;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.Optional;
import java.util.Set;

/**
 * Reads the Bearer access token, rejects blacklisted tokens, and binds both the
 * tenant and the caller for the rest of the request.
 *
 * <p>The tenant in the signed token wins over the {@code X-Tenant} header, so a
 * client cannot point a valid token at another tenant's data.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final TokenStore tokenStore;
    private final PermissionCache permissionCache;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        Optional<String> bearer = extractBearerToken(request);
        if (bearer.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        Optional<Claims> parsed = jwtService.parse(bearer.get(), JwtService.TYPE_ACCESS);
        if (parsed.isEmpty()) {
            chain.doFilter(request, response);
            return;
        }

        Claims claims = parsed.get();
        if (tokenStore.isAccessTokenBlacklisted(claims.getId())) {
            log.debug("Rejected blacklisted access token {}", claims.getId());
            chain.doFilter(request, response);
            return;
        }

        try {
            UserPrincipal principal = toPrincipal(claims);
            TenantContext.set(principal.getTenantId());
            MDC.put("userId", String.valueOf(principal.getId()));

            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities());
            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);

            chain.doFilter(request, response);
        } finally {
            SecurityContextHolder.clearContext();
            MDC.remove("userId");
        }
    }

    private UserPrincipal toPrincipal(Claims claims) {
        Long roleId = numeric(claims.get(JwtService.CLAIM_ROLE_ID));
        Set<String> permissions = roleId == null ? Set.of() : permissionCache.getPermissions(roleId);
        String scope = claims.get(JwtService.CLAIM_SCOPE, String.class);

        return UserPrincipal.builder()
                .id(Long.parseLong(claims.getSubject()))
                .tenantId(numeric(claims.get(JwtService.CLAIM_TENANT)))
                .name(claims.get(JwtService.CLAIM_NAME, String.class))
                .email(claims.get(JwtService.CLAIM_EMAIL, String.class))
                .roleId(roleId)
                .roleCode(claims.get(JwtService.CLAIM_ROLE, String.class))
                .dataScope(scope == null ? DataScope.OWN : DataScope.valueOf(scope))
                .teamId(numeric(claims.get(JwtService.CLAIM_TEAM)))
                .branchId(numeric(claims.get(JwtService.CLAIM_BRANCH)))
                .permissions(permissions)
                .tokenId(claims.getId())
                .mustChangePassword(Boolean.TRUE.equals(claims.get(JwtService.CLAIM_MUST_CHANGE_PASSWORD, Boolean.class)))
                .build();
    }

    private Long numeric(Object value) {
        return value instanceof Number number ? number.longValue() : null;
    }

    private Optional<String> extractBearerToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER_PREFIX)) {
            String token = header.substring(BEARER_PREFIX.length()).trim();
            return token.isEmpty() ? Optional.empty() : Optional.of(token);
        }
        return Optional.empty();
    }
}
