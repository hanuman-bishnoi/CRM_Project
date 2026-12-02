package com.agency.crm.task.entity;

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

/** A task, optionally linked to a lead, order, patient or asset (blueprint module 7). */
@Entity
@Table(name = "tasks")
@Getter
@Setter
public class Task extends TenantEntity {

    public enum Priority { LOW, MEDIUM, HIGH, URGENT }

    public enum Status { PENDING, IN_PROGRESS, DONE, CANCELLED }

    public enum TaskType {
        GENERAL, CALL, FOLLOW_UP, REFILL, VISIT, APPROVAL, DELIVERY, STOCK, COMPLIANCE
    }

    @Column(name = "title", nullable = false, length = 200)
    private String title;

    @Column(name = "description", columnDefinition = "text")
    private String description;

    @Column(name = "assigned_to", nullable = false)
    private Long assignedTo;

    @Column(name = "assigned_by")
    private Long assignedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "priority", nullable = false, length = 10)
    private Priority priority = Priority.MEDIUM;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Enumerated(EnumType.STRING)
    @Column(name = "task_type", nullable = false, length = 30)
    private TaskType taskType = TaskType.GENERAL;

    @Column(name = "due_at")
    private Instant dueAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completion_note", columnDefinition = "text")
    private String completionNote;

    @Column(name = "parent_task_id")
    private Long parentTaskId;

    @Column(name = "ref_type", length = 30)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "is_recurring", nullable = false)
    private boolean recurring = false;

    /** DAILY, WEEKLY:MON, MONTHLY:1 or CUSTOM:<n>d. */
    @Column(name = "recurrence_rule", length = 120)
    private String recurrenceRule;

    @Column(name = "recurrence_parent_id")
    private Long recurrenceParentId;

    @Column(name = "next_run_on")
    private LocalDate nextRunOn;

    @Column(name = "reminder_minutes_before")
    private Integer reminderMinutesBefore;

    @Column(name = "reminder_sent_at")
    private Instant reminderSentAt;

    public boolean isOpen() {
        return status == Status.PENDING || status == Status.IN_PROGRESS;
    }

    public boolean isOverdue() {
        return isOpen() && dueAt != null && dueAt.isBefore(Instant.now());
    }
}
