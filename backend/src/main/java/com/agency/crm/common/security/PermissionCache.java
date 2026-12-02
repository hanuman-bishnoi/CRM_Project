package com.agency.crm.common.security;

import com.agency.crm.auth.repository.PermissionRepository;
import com.agency.crm.common.redis.RedisKeys;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Permission codes per role, cached in Redis for an hour
 * ({@code perm:v2:{roleId}}). Invalidated whenever a role's permissions change,
 * so a revoked permission takes effect on the next request rather than in an
 * hour.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PermissionCache {

    private static final String SEPARATOR = ",";

    private final PermissionRepository permissionRepository;
    private final StringRedisTemplate redis;

    public Set<String> getPermissions(Long roleId) {
        String key = RedisKeys.permissions(roleId);
        try {
            String cached = redis.opsForValue().get(key);
            if (cached != null && !cached.isBlank()) {
                return new LinkedHashSet<>(List.of(cached.split(SEPARATOR)));
            }
        } catch (DataAccessException ex) {
            log.warn("Permission cache read failed for role {}: {}", roleId, ex.getMessage());
        }

        List<String> codes = permissionRepository.findCodesByRoleId(roleId);
        Set<String> permissions = new LinkedHashSet<>(codes);
        try {
            if (!permissions.isEmpty()) {
                redis.opsForValue().set(key, String.join(SEPARATOR, permissions), RedisKeys.PERMISSION_TTL);
            }
        } catch (DataAccessException ex) {
            log.warn("Permission cache write failed for role {}: {}", roleId, ex.getMessage());
        }
        return permissions;
    }

    public void invalidate(Long roleId) {
        try {
            redis.delete(RedisKeys.permissions(roleId));
        } catch (DataAccessException ex) {
            log.warn("Permission cache invalidation failed for role {}: {}", roleId, ex.getMessage());
        }
    }
}
