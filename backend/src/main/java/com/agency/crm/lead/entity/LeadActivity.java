package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

/** The lead's timeline (blueprint screen LD-04 "Timeline" tab). */
@Entity
@Table(name = "lead_activities")
@Getter
@Setter
public class LeadActivity extends TenantEntity {

    public enum ActivityType {
        CREATED, UPDATED, STATUS_CHANGED, ASSIGNED, NOTE_ADDED,
        CALL_LOGGED, FOLLOW_UP_SCHEDULED, FOLLOW_UP_DONE, MESSAGE_SENT,
        ORDER_CREATED, CONVERTED, TASK_CREATED, FILE_UPLOADED, MERGED
    }

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_type", nullable = false, length = 40)
    private ActivityType activityType;

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "detail", columnDefinition = "text")
    private String detail;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "meta", columnDefinition = "jsonb")
    private String meta;

    @Column(name = "ref_type", length = 40)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt = Instant.now();

    public static LeadActivity of(Long leadId, ActivityType type, String title, String detail) {
        LeadActivity activity = new LeadActivity();
        activity.setLeadId(leadId);
        activity.setActivityType(type);
        activity.setTitle(title);
        activity.setDetail(detail);
        return activity;
    }
}
