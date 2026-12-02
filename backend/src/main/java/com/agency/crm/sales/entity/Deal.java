package com.agency.crm.sales.entity;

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
@Table(name = "deals")
@Getter
@Setter
public class Deal extends TenantEntity {

    public enum Status { OPEN, WON, LOST }

    @Column(name = "title", nullable = false, length = 180)
    private String title;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "pipeline_id", nullable = false)
    private Long pipelineId;

    @Column(name = "stage_id", nullable = false)
    private Long stageId;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "value", nullable = false, precision = 14, scale = 2)
    private BigDecimal value = BigDecimal.ZERO;

    @Column(name = "probability", nullable = false)
    private int probability = 0;

    @Column(name = "expected_close_on")
    private LocalDate expectedCloseOn;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.OPEN;

    @Column(name = "lost_reason", length = 250)
    private String lostReason;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    public boolean isOpen() {
        return status == Status.OPEN;
    }

    /** Pipeline value is weighted by probability on the dashboard. */
    public BigDecimal weightedValue() {
        return value.multiply(BigDecimal.valueOf(probability))
                .divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
    }
}
