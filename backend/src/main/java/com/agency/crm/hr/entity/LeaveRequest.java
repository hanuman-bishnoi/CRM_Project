package com.agency.crm.hr.entity;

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

@Entity
@Table(name = "leave_requests")
@Getter
@Setter
public class LeaveRequest extends TenantEntity {

    public enum Status { PENDING, APPROVED, REJECTED, CANCELLED, WITHDRAWN }

    public enum HalfDaySession { FIRST, SECOND }

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "leave_type_id", nullable = false)
    private Long leaveTypeId;

    @Column(name = "from_date", nullable = false)
    private LocalDate fromDate;

    @Column(name = "to_date", nullable = false)
    private LocalDate toDate;

    @Column(name = "is_half_day", nullable = false)
    private boolean halfDay = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "half_day_session", length = 10)
    private HalfDaySession halfDaySession;

    @Column(name = "days", nullable = false, precision = 5, scale = 1)
    private BigDecimal days;

    @Column(name = "reason", nullable = false, length = 500)
    private String reason;

    @Column(name = "contact_during_leave", length = 20)
    private String contactDuringLeave;

    @Column(name = "document_file_id")
    private Long documentFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "approver_id")
    private Long approverId;

    @Column(name = "decided_at")
    private Instant decidedAt;

    @Column(name = "decision_comment", length = 400)
    private String decisionComment;

    @Column(name = "applied_at", nullable = false)
    private Instant appliedAt = Instant.now();

    public boolean isOpen() {
        return status == Status.PENDING;
    }
}
