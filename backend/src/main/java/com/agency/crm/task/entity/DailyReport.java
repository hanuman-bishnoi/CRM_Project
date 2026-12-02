package com.agency.crm.task.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Daily work report (DSR). The activity counters are snapshotted at submit
 * time, so a past report never changes when the underlying data does.
 */
@Entity
@Table(name = "daily_reports")
@Getter
@Setter
public class DailyReport extends TenantEntity {

    public enum Status { DRAFT, SUBMITTED, REVIEWED }

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "calls_made", nullable = false)
    private int callsMade = 0;

    @Column(name = "calls_connected", nullable = false)
    private int callsConnected = 0;

    @Column(name = "talk_time_minutes", nullable = false)
    private int talkTimeMinutes = 0;

    @Column(name = "leads_added", nullable = false)
    private int leadsAdded = 0;

    @Column(name = "follow_ups_done", nullable = false)
    private int followUpsDone = 0;

    @Column(name = "tasks_completed", nullable = false)
    private int tasksCompleted = 0;

    @Column(name = "visits_done", nullable = false)
    private int visitsDone = 0;

    @Column(name = "orders_created", nullable = false)
    private int ordersCreated = 0;

    @Column(name = "order_value", nullable = false, precision = 14, scale = 2)
    private BigDecimal orderValue = BigDecimal.ZERO;

    @Column(name = "work_summary", nullable = false, columnDefinition = "text")
    private String workSummary;

    @Column(name = "blockers", columnDefinition = "text")
    private String blockers;

    @Column(name = "plan_for_tomorrow", columnDefinition = "text")
    private String planForTomorrow;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.SUBMITTED;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewer_comment", columnDefinition = "text")
    private String reviewerComment;

    @Column(name = "submitted_at")
    private Instant submittedAt;
}
