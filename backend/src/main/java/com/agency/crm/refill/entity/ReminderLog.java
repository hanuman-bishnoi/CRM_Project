package com.agency.crm.refill.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/** One reminder attempt for one patient and one due date. */
@Entity
@Table(name = "reminder_logs")
@Getter
@Setter
public class ReminderLog extends TenantEntity {

    public enum ReminderType { REFILL_CALL, REFILL_MESSAGE, ADHERENCE_CALL, PAYMENT_CALL, APPOINTMENT }

    public enum Outcome {
        ORDER_PLACED, WILL_ORDER_LATER, NOT_REQUIRED, SWITCHED_PHARMACY,
        NOT_REACHABLE, DECEASED, DOCTOR_STOPPED
    }

    public enum Status { PENDING, CONTACTED, CONVERTED, FAILED, SKIPPED }

    @Column(name = "refill_schedule_id")
    private Long refillScheduleId;

    @Column(name = "campaign_id")
    private Long campaignId;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "reminder_type", nullable = false, length = 25)
    private ReminderType reminderType = ReminderType.REFILL_CALL;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "task_id")
    private Long taskId;

    @Column(name = "call_log_id")
    private Long callLogId;

    @Column(name = "message_log_id")
    private Long messageLogId;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "contacted_at")
    private Instant contactedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", length = 25)
    private Outcome outcome;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "outcome_notes", length = 400)
    private String outcomeNotes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;
}
