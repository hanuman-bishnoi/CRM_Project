package com.agency.crm.auth.web;

import com.agency.crm.common.config.CrmProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Refresh token cookie: HttpOnly + Secure + SameSite (blueprint 7.1), so the
 * browser never exposes it to JavaScript and the access token can stay in
 * memory only.
 */
@Component
@RequiredArgsConstructor
public class RefreshCookieFactory {

    private final CrmProperties properties;

    public ResponseCookie create(String refreshToken, Instant expiresAt) {
        Duration maxAge = Duration.between(Instant.now(), expiresAt);
        return build(refreshToken, maxAge.isNegative() ? Duration.ZERO : maxAge);
    }

    public ResponseCookie clear() {
        return build("", Duration.ZERO);
    }

    public String cookieName() {
        return properties.getSecurity().getCookie().getRefreshName();
    }

    private ResponseCookie build(String value, Duration maxAge) {
        CrmProperties.Security.Cookie config = properties.getSecurity().getCookie();
        ResponseCookie.ResponseCookieBuilder builder = ResponseCookie.from(config.getRefreshName(), value)
                .httpOnly(true)
                .secure(config.isSecure())
                .sameSite(config.getSameSite())
                .path("/api/v1/auth")
                .maxAge(maxAge);
        if (config.getDomain() != null && !config.getDomain().isBlank()) {
            builder.domain(config.getDomain());
        }
        return builder.build();
    }
}
