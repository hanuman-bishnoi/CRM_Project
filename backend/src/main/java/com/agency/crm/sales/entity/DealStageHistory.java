package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** Stage movement history, which gives the funnel its time-in-stage numbers. */
@Entity
@Table(name = "deal_stage_history")
@Getter
@Setter
public class DealStageHistory extends TenantEntity {

    @Column(name = "deal_id", nullable = false)
    private Long dealId;

    @Column(name = "from_stage_id")
    private Long fromStageId;

    @Column(name = "to_stage_id", nullable = false)
    private Long toStageId;

    @Column(name = "changed_by")
    private Long changedBy;

    @Column(name = "changed_at", nullable = false)
    private Instant changedAt = Instant.now();

    @Column(name = "days_in_stage")
    private Integer daysInStage;

    @Column(name = "note", length = 300)
    private String note;
}
