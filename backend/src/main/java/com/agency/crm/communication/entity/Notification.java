package com.agency.crm.communication.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "notifications")
@Getter
@Setter
public class Notification extends TenantEntity {

    public enum Type {
        FOLLOW_UP_DUE, TASK_ASSIGNED, TASK_COMMENT, LEAVE_APPLIED, LEAVE_APPROVED,
        LEAVE_REJECTED, LEAD_ASSIGNED, CALL_MISSED, LOW_STOCK, NEAR_EXPIRY,
        RX_PENDING, RX_APPROVED, RX_REJECTED, ORDER_STATUS, PAYMENT_RECEIVED,
        SHIPMENT_UPDATE, REFILL_DUE, POLICY_PENDING, ANNOUNCEMENT, BIRTHDAY,
        WORK_ANNIVERSARY, CHAT_MESSAGE, CHAT_MENTION, CALL_INCOMING, TICKET_SLA,
        DSR_PENDING, ASSET_ASSIGNED, APPROVAL_PENDING, SYSTEM
    }

    public enum Severity { INFO, SUCCESS, WARNING, DANGER }

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 40)
    private Type type;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "body", length = 600)
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 10)
    private Severity severity = Severity.INFO;

    @Column(name = "ref_type", length = 30)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "action_url", length = 300)
    private String actionUrl;

    @Column(name = "is_read", nullable = false)
    private boolean read = false;

    @Column(name = "read_at")
    private Instant readAt;

    @Column(name = "pushed_at")
    private Instant pushedAt;
}
