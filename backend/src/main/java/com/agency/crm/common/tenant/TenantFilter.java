package com.agency.crm.common.tenant;

import com.agency.crm.common.config.CrmProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Binds the tenant for the request before anything else runs, so even the
 * authentication queries are tenant-filtered.
 *
 * <p>Resolution order: explicit header, then subdomain (when enabled), then the
 * configured default tenant. The JWT's own tenant claim is verified later in
 * {@link com.agency.crm.common.security.JwtAuthenticationFilter}: a token issued
 * for another tenant is rejected rather than silently honoured.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
@RequiredArgsConstructor
@Slf4j
public class TenantFilter extends OncePerRequestFilter {

    private final TenantService tenantService;
    private final CrmProperties properties;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain chain) throws ServletException, IOException {
        try {
            resolveTenant(request).ifPresent(tenant -> {
                TenantContext.set(tenant.getId());
                MDC.put("tenant", tenant.getCode());
            });
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
            MDC.remove("tenant");
        }
    }

    private java.util.Optional<Tenant> resolveTenant(HttpServletRequest request) {
        String headerValue = request.getHeader(properties.getTenant().getHeaderName());
        if (StringUtils.hasText(headerValue)) {
            java.util.Optional<Tenant> byCode = tenantService.findByCode(headerValue.trim());
            if (byCode.isPresent()) {
                return byCode;
            }
            log.debug("Unknown tenant code '{}' in {} header", headerValue, properties.getTenant().getHeaderName());
        }

        if (properties.getTenant().isResolveFromSubdomain()) {
            java.util.Optional<Tenant> bySubdomain = resolveFromHost(request.getServerName());
            if (bySubdomain.isPresent()) {
                return bySubdomain;
            }
        }

        return tenantService.findByCode(properties.getTenant().getDefaultCode());
    }

    private java.util.Optional<Tenant> resolveFromHost(String host) {
        if (!StringUtils.hasText(host)) {
            return java.util.Optional.empty();
        }
        java.util.Optional<Tenant> byDomain = tenantService.findByDomain(host);
        if (byDomain.isPresent()) {
            return byDomain;
        }
        String baseDomain = properties.getTenant().getBaseDomain();
        if (StringUtils.hasText(baseDomain) && host.endsWith("." + baseDomain)) {
            String subdomain = host.substring(0, host.length() - baseDomain.length() - 1);
            if (StringUtils.hasText(subdomain) && !"www".equalsIgnoreCase(subdomain)) {
                return tenantService.findByCode(subdomain);
            }
        }
        return java.util.Optional.empty();
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return path.startsWith("/actuator");
    }
}
