package com.agency.crm.system.service;

import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.security.UserPrincipal;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Writes the audit trail required by blueprint 7.6 and 7.8: logins, exports,
 * recording playback, role changes, deletes, and every read of patient health
 * data.
 *
 * <p>Runs in its own transaction so an audit write never rolls back, and never
 * blocks, the business operation it describes.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String entity, Long entityId, AuditLog.Action action, String description) {
        write(entity, entityId, action, description, null, null, false);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSensitive(String entity, Long entityId, AuditLog.Action action, String description) {
        write(entity, entityId, action, description, null, null, true);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordChange(String entity, Long entityId, AuditLog.Action action,
                             Map<String, Object> before, Map<String, Object> after) {
        write(entity, entityId, action, null, before, after, false);
    }

    private void write(String entity, Long entityId, AuditLog.Action action, String description,
                       Map<String, Object> before, Map<String, Object> after, boolean sensitive) {
        try {
            Long tenantId = TenantContext.get();
            if (tenantId == null) {
                log.debug("Skipping audit for {} {}: no tenant bound", entity, action);
                return;
            }

            AuditLog entry = new AuditLog();
            entry.setEntity(entity);
            entry.setEntityId(entityId);
            entry.setAction(action);
            entry.setDescription(description);
            entry.setSensitive(sensitive);
            entry.setRequestId(MDC.get("requestId"));

            SecurityUtils.currentUser().ifPresent(principal -> applyActor(entry, principal));
            applyRequestInfo(entry);

            if (before != null) {
                entry.setOldValue(toJson(before));
            }
            if (after != null) {
                entry.setNewValue(toJson(after));
                if (before != null) {
                    entry.setChangedFields(String.join(",", changedKeys(before, after)));
                }
            }

            auditLogRepository.save(entry);
        } catch (RuntimeException ex) {
            // Auditing must never break the request it is describing.
            log.error("Failed to write audit entry for {} {} {}", entity, entityId, action, ex);
        }
    }

    private void applyActor(AuditLog entry, UserPrincipal principal) {
        entry.setUserId(principal.getId());
        entry.setUserName(principal.getName());
        entry.setRoleCode(principal.getRoleCode());
    }

    private void applyRequestInfo(AuditLog entry) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            return;
        }
        var request = attributes.getRequest();
        entry.setIpAddress(clientIp(request.getHeader("X-Forwarded-For"), request.getRemoteAddr()));
        entry.setUserAgent(truncate(request.getHeader("User-Agent"), 400));
        entry.setHttpMethod(request.getMethod());
        entry.setEndpoint(truncate(request.getRequestURI(), 250));
    }

    private String clientIp(String forwardedFor, String remoteAddr) {
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return truncate(forwardedFor.split(",")[0].trim(), 45);
        }
        return truncate(remoteAddr, 45);
    }

    private List<String> changedKeys(Map<String, Object> before, Map<String, Object> after) {
        return after.keySet().stream()
                .filter(key -> !java.util.Objects.equals(before.get(key), after.get(key)))
                .toList();
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(String entity, Long userId, AuditLog.Action action,
                                 Instant from, Instant to, boolean sensitiveOnly, Pageable pageable) {
        org.springframework.data.jpa.domain.Specification<AuditLog> filter =
                (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (entity != null && !entity.isBlank()) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("entity"), entity));
        }
        if (userId != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("userId"), userId));
        }
        if (action != null) {
            filter = filter.and((root, query, cb) -> cb.equal(root.get("action"), action));
        }
        if (from != null) {
            filter = filter.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from));
        }
        if (to != null) {
            filter = filter.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("createdAt"), to));
        }
        if (sensitiveOnly) {
            filter = filter.and((root, query, cb) -> cb.isTrue(root.get("sensitive")));
        }
        return auditLogRepository.findAll(filter, pageable);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> forEntity(String entity, Long entityId, Pageable pageable) {
        return auditLogRepository.findByEntityAndEntityIdOrderByCreatedAtDesc(entity, entityId, pageable);
    }

    /** Access trail for one patient: who read their health data and when. */
    @Transactional(readOnly = true)
    public Page<AuditLog> patientAccessTrail(Long patientId, Pageable pageable) {
        return auditLogRepository.findAccessTrail(patientId,
                List.of(AuditLog.Action.VIEW_SENSITIVE, AuditLog.Action.DOWNLOAD), pageable);
    }
}
