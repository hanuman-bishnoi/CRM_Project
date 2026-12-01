package com.agency.crm.common.security;

import com.agency.crm.common.config.CrmProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues and reads JWTs.
 *
 * <p>Access token: 15 minutes, HS512, carries tenant, role and permissions so no
 * database hit is needed per request. Refresh token: 7 days, rotated on every
 * use, and only its id travels in the JWT — the Redis entry is the real source
 * of truth (see {@link TokenStore}).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class JwtService {

    public static final String CLAIM_TENANT = "tid";
    public static final String CLAIM_ROLE = "role";
    public static final String CLAIM_ROLE_ID = "rid";
    public static final String CLAIM_SCOPE = "scope";
    public static final String CLAIM_TEAM = "team";
    public static final String CLAIM_BRANCH = "branch";
    public static final String CLAIM_NAME = "name";
    public static final String CLAIM_EMAIL = "email";
    public static final String CLAIM_TYPE = "typ";
    public static final String CLAIM_MUST_CHANGE_PASSWORD = "mcp";

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private final CrmProperties properties;
    private SecretKey signingKey;

    @PostConstruct
    void init() {
        String secret = properties.getSecurity().getJwt().getSecret();
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 64) {
            throw new IllegalStateException(
                    "crm.security.jwt.secret must be at least 64 bytes for HS512. Set the JWT_SECRET env variable.");
        }
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    public record AccessToken(String token, String tokenId, Instant expiresAt) {
    }

    public record RefreshToken(String token, String tokenId, Instant expiresAt) {
    }

    public AccessToken issueAccessToken(UserPrincipal user) {
        String tokenId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiry = now.plus(Duration.ofMinutes(properties.getSecurity().getJwt().getAccessTokenMinutes()));

        String token = Jwts.builder()
                .id(tokenId)
                .issuer(properties.getSecurity().getJwt().getIssuer())
                .subject(String.valueOf(user.getId()))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim(CLAIM_TYPE, TYPE_ACCESS)
                .claim(CLAIM_TENANT, user.getTenantId())
                .claim(CLAIM_NAME, user.getName())
                .claim(CLAIM_EMAIL, user.getEmail())
                .claim(CLAIM_ROLE, user.getRoleCode())
                .claim(CLAIM_ROLE_ID, user.getRoleId())
                .claim(CLAIM_SCOPE, user.getDataScope().name())
                .claim(CLAIM_TEAM, user.getTeamId())
                .claim(CLAIM_BRANCH, user.getBranchId())
                .claim(CLAIM_MUST_CHANGE_PASSWORD, user.isMustChangePassword())
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();

        return new AccessToken(token, tokenId, expiry);
    }

    public RefreshToken issueRefreshToken(Long userId, Long tenantId) {
        String tokenId = UUID.randomUUID().toString();
        Instant now = Instant.now();
        Instant expiry = now.plus(Duration.ofDays(properties.getSecurity().getJwt().getRefreshTokenDays()));

        String token = Jwts.builder()
                .id(tokenId)
                .issuer(properties.getSecurity().getJwt().getIssuer())
                .subject(String.valueOf(userId))
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .claim(CLAIM_TYPE, TYPE_REFRESH)
                .claim(CLAIM_TENANT, tenantId)
                .signWith(signingKey, Jwts.SIG.HS512)
                .compact();

        return new RefreshToken(token, tokenId, expiry);
    }

    /** Parses and verifies a token. Empty when the signature, type or expiry fails. */
    public Optional<Claims> parse(String token, String expectedType) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .requireIssuer(properties.getSecurity().getJwt().getIssuer())
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            if (!expectedType.equals(claims.get(CLAIM_TYPE, String.class))) {
                log.debug("Rejected token: expected type {} but got {}", expectedType, claims.get(CLAIM_TYPE));
                return Optional.empty();
            }
            return Optional.of(claims);
        } catch (ExpiredJwtException ex) {
            log.debug("Rejected token: expired at {}", ex.getClaims().getExpiration());
            return Optional.empty();
        } catch (JwtException | IllegalArgumentException ex) {
            log.debug("Rejected token: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    public Map<String, Object> describe(Claims claims) {
        return Map.of(
                "userId", Long.parseLong(claims.getSubject()),
                "tenantId", claims.get(CLAIM_TENANT, Number.class).longValue(),
                "tokenId", claims.getId());
    }

    public Duration remainingValidity(Claims claims) {
        Instant expiry = claims.getExpiration().toInstant();
        Duration remaining = Duration.between(Instant.now(), expiry);
        return remaining.isNegative() ? Duration.ZERO : remaining;
    }

    public int accessTokenMinutes() {
        return properties.getSecurity().getJwt().getAccessTokenMinutes();
    }

    public int refreshTokenDays() {
        return properties.getSecurity().getJwt().getRefreshTokenDays();
    }
}
