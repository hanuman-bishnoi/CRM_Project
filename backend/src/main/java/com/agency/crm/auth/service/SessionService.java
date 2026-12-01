package com.agency.crm.auth.service;

import com.agency.crm.auth.dto.AuthDtos.SessionResponse;
import com.agency.crm.auth.entity.UserSession;
import com.agency.crm.auth.repository.UserSessionRepository;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.TokenStore;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/** "Sessions and devices" screens plus admin force-logout. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SessionService {

    private final UserSessionRepository sessionRepository;
    private final TokenStore tokenStore;
    private final AuditService auditService;

    public List<SessionResponse> listMySessions(Long userId, String currentAccessTokenId) {
        return sessionRepository.findByUserIdAndRevokedAtIsNullOrderByLastActiveAtDesc(userId).stream()
                .filter(UserSession::isActive)
                .map(session -> toResponse(session, false))
                .toList();
    }

    public List<SessionResponse> listUserSessions(Long userId) {
        return sessionRepository.findByUserIdAndRevokedAtIsNullOrderByLastActiveAtDesc(userId).stream()
                .map(session -> toResponse(session, false))
                .toList();
    }

    @Transactional
    public void revokeMySession(Long userId, Long sessionId) {
        UserSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new NotFoundException("Session", sessionId));
        if (!Objects.equals(session.getUserId(), userId)) {
            throw new AccessDeniedDataScopeException();
        }
        revoke(session, "USER_REVOKED");
    }

    @Transactional
    public void revokeSessionAsAdmin(Long sessionId) {
        UserSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> new NotFoundException("Session", sessionId));
        revoke(session, "ADMIN_REVOKED");
        auditService.record("UserSession", sessionId, AuditLog.Action.FORCE_LOGOUT,
                "Admin signed out a device for user " + session.getUserId());
    }

    private void revoke(UserSession session, String reason) {
        session.revoke(reason);
        sessionRepository.save(session);
        tokenStore.revokeRefreshToken(session.getUserId(), session.getTokenId());
    }

    @Transactional
    public int purgeExpired(Instant cutoff) {
        return sessionRepository.deleteExpiredBefore(cutoff);
    }

    private SessionResponse toResponse(UserSession session, boolean current) {
        return new SessionResponse(session.getId(), session.getIpAddress(), session.getUserAgent(),
                session.getIssuedAt(), session.getLastActiveAt(), session.getExpiresAt(), current);
    }
}
