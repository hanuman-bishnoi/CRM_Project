package com.agency.crm.support.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** A customer complaint or request, tracked against an SLA (blueprint module 18). */
@Entity
@Table(name = "support_tickets")
@Getter
@Setter
public class SupportTicket extends TenantEntity {

    public enum Category {
        WRONG_MEDICINE, DELAY, REFUND, QUALITY, BILLING, DELIVERY, PRESCRIPTION,
        SIDE_EFFECT, APP_ISSUE, OTHER
    }

    public enum Priority { LOW, MEDIUM, HIGH, URGENT }

    public enum Channel { CALL, WHATSAPP, EMAIL, WALK_IN, APP, INTERNAL }

    public enum Status {
        OPEN, IN_PROGRESS, WAITING_CUSTOMER, ESCALATED, RESOLVED, CLOSED, REOPENED
    }

    @Column(name = "ticket_no", nullable = false, length = 40)
    private String ticketNo;

    @Column(name = "subject", nullable = false, length = 250)
    private String subject;

    @Column(name = "description", nullable = false, columnDefinition = "text")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 30)
    private Category category = Category.OTHER;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private Priority priority = Priority.MEDIUM;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "shipment_id")
    private Long shipmentId;

    @Column(name = "raised_by")
    private Long raisedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "raised_channel", nullable = false, length = 20)
    private Channel raisedChannel = Channel.CALL;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "team_id")
    private Long teamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.OPEN;

    @Column(name = "sla_hours", nullable = false)
    private int slaHours = 24;

    @Column(name = "sla_due_at")
    private Instant slaDueAt;

    @Column(name = "first_response_at")
    private Instant firstResponseAt;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "is_sla_breached", nullable = false)
    private boolean slaBreached = false;

    @Column(name = "resolution", columnDefinition = "text")
    private String resolution;

    @Column(name = "satisfaction_rating")
    private Integer satisfactionRating;

    @Column(name = "refund_id")
    private Long refundId;

    @Column(name = "escalated_to")
    private Long escalatedTo;

    @Column(name = "escalated_at")
    private Instant escalatedAt;

    public boolean isOpen() {
        return status != Status.RESOLVED && status != Status.CLOSED;
    }
}
