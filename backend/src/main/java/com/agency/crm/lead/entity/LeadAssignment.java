package com.agency.crm.lead.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Full reassignment history for a lead. */
@Entity
@Table(name = "lead_assignments")
@Getter
@Setter
public class LeadAssignment extends TenantEntity {

    public enum Method { MANUAL, ROUND_ROBIN, BULK, IMPORT, CAMPAIGN }

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Column(name = "from_user_id")
    private Long fromUserId;

    @Column(name = "to_user_id", nullable = false)
    private Long toUserId;

    @Column(name = "assigned_by")
    private Long assignedBy;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt = Instant.now();

    @Enumerated(EnumType.STRING)
    @Column(name = "method", nullable = false, length = 20)
    private Method method = Method.MANUAL;

    @Column(name = "reason", length = 200)
    private String reason;
}
