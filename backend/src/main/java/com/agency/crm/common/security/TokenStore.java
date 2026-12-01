package com.agency.crm.common.security;

import com.agency.crm.common.redis.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Set;

/**
 * Redis-backed refresh token store and access token blacklist.
 *
 * <p>Refresh tokens rotate: every use stores a new id and deletes the old one,
 * so a stolen token stops working as soon as the real client refreshes. Logout
 * blacklists the access token's jti for its remaining lifetime, which is what
 * makes the blueprint's "old token after logout -> 401" case pass.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TokenStore {

    private static final String PRESENT = "1";

    private final StringRedisTemplate redis;

    public void storeRefreshToken(Long userId, String tokenId, Duration ttl) {
        redis.opsForValue().set(RedisKeys.refreshToken(userId, tokenId), PRESENT, ttl);
        redis.opsForSet().add(RedisKeys.activeSessions(userId), tokenId);
        redis.expire(RedisKeys.activeSessions(userId), RedisKeys.SESSION_TTL);
    }

    public boolean isRefreshTokenValid(Long userId, String tokenId) {
        return Boolean.TRUE.equals(redis.hasKey(RedisKeys.refreshToken(userId, tokenId)));
    }

    public void revokeRefreshToken(Long userId, String tokenId) {
        redis.delete(RedisKeys.refreshToken(userId, tokenId));
        redis.opsForSet().remove(RedisKeys.activeSessions(userId), tokenId);
    }

    /** Force logout everywhere: used on password change, role change and admin action. */
    public int revokeAllRefreshTokens(Long userId) {
        Set<String> keys = redis.keys(RedisKeys.refreshTokenPattern(userId));
        int removed = 0;
        if (keys != null && !keys.isEmpty()) {
            Long deleted = redis.delete(keys);
            removed = deleted == null ? 0 : deleted.intValue();
        }
        redis.delete(RedisKeys.activeSessions(userId));
        return removed;
    }

    public Set<String> listActiveTokenIds(Long userId) {
        Set<String> members = redis.opsForSet().members(RedisKeys.activeSessions(userId));
        return members == null ? Set.of() : members;
    }

    public void blacklistAccessToken(String jti, Duration remaining) {
        if (jti == null || remaining == null || remaining.isZero() || remaining.isNegative()) {
            return;
        }
        redis.opsForValue().set(RedisKeys.accessBlacklist(jti), PRESENT, remaining);
    }

    public boolean isAccessTokenBlacklisted(String jti) {
        return jti != null && Boolean.TRUE.equals(redis.hasKey(RedisKeys.accessBlacklist(jti)));
    }
}
