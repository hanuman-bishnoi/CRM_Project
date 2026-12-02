package com.agency.crm.common.redis;

import java.time.Duration;

/**
 * Every Redis key the application uses, in one place (blueprint section 6).
 *
 * <p>Keys built from a tenant-unique id (userId, roleId) need no tenant prefix
 * because those ids are unique across the whole deployment. Keys built from a
 * natural value (a phone number, a team pointer) are tenant-prefixed so two
 * clients never collide.
 */
public final class RedisKeys {

    private RedisKeys() {
    }

    public static final Duration REFRESH_TTL = Duration.ofDays(7);
    public static final Duration SESSION_TTL = Duration.ofDays(7);
    public static final Duration LOGIN_RATE_TTL = Duration.ofMinutes(15);
    public static final Duration API_RATE_TTL = Duration.ofMinutes(1);
    public static final Duration PERMISSION_TTL = Duration.ofHours(1);
    public static final Duration DASHBOARD_TTL = Duration.ofMinutes(5);
    public static final Duration LEAD_LOCK_TTL = Duration.ofSeconds(30);
    public static final Duration PRESENCE_TTL = Duration.ofSeconds(60);
    public static final Duration OTP_TTL = Duration.ofMinutes(5);

    public static String refreshToken(Long userId, String tokenId) {
        return "auth:refresh:" + userId + ":" + tokenId;
    }

    public static String refreshTokenPattern(Long userId) {
        return "auth:refresh:" + userId + ":*";
    }

    public static String accessBlacklist(String jti) {
        return "auth:blacklist:" + jti;
    }

    public static String activeSessions(Long userId) {
        return "auth:session:" + userId;
    }

    public static String loginRateLimit(String ip) {
        return "rl:login:" + ip;
    }

    public static String apiRateLimit(Long userId, long minuteEpoch) {
        return "rl:api:" + userId + ":" + minuteEpoch;
    }

    public static String permissions(Long roleId) {
        return "perm:v2:" + roleId;
    }

    public static String dashboard(Long userId, String type) {
        return "dash:" + userId + ":" + type;
    }

    public static String dailyMis(Long tenantId, String dateIso, Long branchId) {
        return "mis:" + tenantId + ":" + dateIso + ":" + (branchId == null ? "all" : branchId);
    }

    public static String leadDuplicateLock(Long tenantId, String phone) {
        return "t:" + tenantId + ":lead:lock:" + phone;
    }

    public static String roundRobinPointer(Long tenantId, Long teamId) {
        return "t:" + tenantId + ":lead:rr:" + teamId;
    }

    public static String presence(Long userId) {
        return "presence:" + userId;
    }

    public static String typing(Long roomId) {
        return "chat:typing:" + roomId;
    }

    public static String chatTopic() {
        return "crm:chat:broadcast";
    }

    public static String otp(Long tenantId, String phone) {
        return "t:" + tenantId + ":otp:" + phone;
    }

    public static String turnCredential(Long userId) {
        return "rtc:turn:" + userId;
    }
}
