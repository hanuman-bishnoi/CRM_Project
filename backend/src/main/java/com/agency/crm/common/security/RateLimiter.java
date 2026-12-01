package com.agency.crm.common.security;

import com.agency.crm.common.config.CrmProperties;
import com.agency.crm.common.redis.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/**
 * Fixed-window counters in Redis: login attempts per IP and API calls per user
 * per minute (blueprint 7.3). Fails open if Redis is unreachable, because losing
 * the cache should not lock everybody out of the CRM.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class RateLimiter {

    private final StringRedisTemplate redis;
    private final CrmProperties properties;

    public boolean allowLogin(String ip) {
        return allow(RedisKeys.loginRateLimit(ip),
                properties.getSecurity().getRateLimit().getLoginPer15min(),
                RedisKeys.LOGIN_RATE_TTL);
    }

    public boolean allowApiCall(Long userId) {
        long minute = Instant.now().getEpochSecond() / 60;
        return allow(RedisKeys.apiRateLimit(userId, minute),
                properties.getSecurity().getRateLimit().getApiPerMinute(),
                RedisKeys.API_RATE_TTL);
    }

    /** Generic counter, used by chat message limits too. */
    public boolean allow(String key, int limit, Duration window) {
        try {
            Long count = redis.opsForValue().increment(key);
            if (count == null) {
                return true;
            }
            if (count == 1L) {
                redis.expire(key, window);
            }
            return count <= limit;
        } catch (DataAccessException ex) {
            log.warn("Rate limiter unavailable, allowing request: {}", ex.getMessage());
            return true;
        }
    }

    public long remaining(String key, int limit) {
        try {
            String value = redis.opsForValue().get(key);
            long used = value == null ? 0L : Long.parseLong(value);
            return Math.max(0L, limit - used);
        } catch (DataAccessException | NumberFormatException ex) {
            return limit;
        }
    }
}
