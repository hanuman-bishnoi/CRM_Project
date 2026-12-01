package com.agency.crm.telecaller.entity;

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
@Table(name = "follow_ups")
@Getter
@Setter
public class FollowUp extends TenantEntity {

    public enum FollowUpType { CALL, CALLBACK, VISIT, MESSAGE, REFILL }

    public enum Status { PENDING, DONE, MISSED, CANCELLED }

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "assigned_to", nullable = false)
    private Long assignedTo;

    @Column(name = "scheduled_at", nullable = false)
    private Instant scheduledAt;

    @Column(name = "remind_before_minutes", nullable = false)
    private int remindBeforeMinutes = 15;

    @Enumerated(EnumType.STRING)
    @Column(name = "follow_up_type", nullable = false, length = 20)
    private FollowUpType followUpType = FollowUpType.CALL;

    @Column(name = "purpose", length = 200)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "outcome_notes", columnDefinition = "text")
    private String outcomeNotes;

    @Column(name = "call_log_id")
    private Long callLogId;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    public boolean isOverdue() {
        return status == Status.PENDING && scheduledAt.isBefore(Instant.now());
    }
}
