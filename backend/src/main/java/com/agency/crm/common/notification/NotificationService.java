package com.agency.crm.common.notification;

import com.agency.crm.communication.entity.Notification;
import com.agency.crm.communication.repository.NotificationRepository;
import com.agency.crm.common.tenant.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

/**
 * In-app notifications, pushed over the same WebSocket the chat uses
 * (blueprint module 8). No SMS or WhatsApp API in V1.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final SimpMessagingTemplate messagingTemplate;

    @Transactional
    public Notification notify(Long userId, Notification.Type type, String title, String body,
                               String refType, Long refId, String actionUrl) {
        return notify(userId, type, title, body, refType, refId, actionUrl, Notification.Severity.INFO);
    }

    @Transactional
    public Notification notify(Long userId, Notification.Type type, String title, String body,
                               String refType, Long refId, String actionUrl,
                               Notification.Severity severity) {
        Notification notification = new Notification();
        notification.setUserId(userId);
        notification.setType(type);
        notification.setTitle(title);
        notification.setBody(body);
        notification.setRefType(refType);
        notification.setRefId(refId);
        notification.setActionUrl(actionUrl);
        notification.setSeverity(severity);

        Notification saved = notificationRepository.save(notification);
        push(saved);
        return saved;
    }

    @Transactional
    public void notifyAll(Collection<Long> userIds, Notification.Type type, String title, String body,
                          String refType, Long refId, String actionUrl) {
        userIds.forEach(userId -> notify(userId, type, title, body, refType, refId, actionUrl));
    }

    /**
     * Creates the notification only if the same one was not already sent today.
     * Used by the daily jobs so a restart cannot double-notify (blueprint test:
     * "birthday job ek din mein dobara notification nahi bhejta").
     */
    @Transactional
    public boolean notifyOncePerDay(Long userId, Notification.Type type, String title, String body,
                                    String refType, Long refId, String actionUrl) {
        Instant startOfDay = Instant.now().minusSeconds(24L * 3600);
        boolean exists = notificationRepository.existsRecentDuplicate(userId, type, refType, refId, startOfDay);
        if (exists) {
            return false;
        }
        notify(userId, type, title, body, refType, refId, actionUrl);
        return true;
    }

    private void push(Notification notification) {
        try {
            messagingTemplate.convertAndSendToUser(
                    String.valueOf(notification.getUserId()),
                    "/queue/notifications",
                    NotificationPayload.from(notification));
            notification.setPushedAt(Instant.now());
        } catch (RuntimeException ex) {
            // Offline users pick it up from the REST endpoint on next login.
            log.debug("WebSocket push skipped for user {}: {}", notification.getUserId(), ex.getMessage());
        }
    }

    public record NotificationPayload(Long id, String type, String title, String body, String severity,
                                      String refType, Long refId, String actionUrl, Instant createdAt) {
        static NotificationPayload from(Notification notification) {
            return new NotificationPayload(notification.getId(), notification.getType().name(),
                    notification.getTitle(), notification.getBody(), notification.getSeverity().name(),
                    notification.getRefType(), notification.getRefId(), notification.getActionUrl(),
                    notification.getCreatedAt());
        }
    }

    @Transactional(readOnly = true)
    public long unreadCount(Long userId) {
        return notificationRepository.countByUserIdAndReadFalseAndDeletedAtIsNull(userId);
    }

    @Transactional
    public void markRead(Long userId, List<Long> ids) {
        notificationRepository.markRead(userId, ids, Instant.now());
    }

    @Transactional
    public int markAllRead(Long userId) {
        return notificationRepository.markAllRead(userId, Instant.now());
    }

    /** Lets jobs fan out notifications for a specific tenant. */
    public void withTenant(Long tenantId, Runnable work) {
        TenantContext.runWith(tenantId, work);
    }
}
