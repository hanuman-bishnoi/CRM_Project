package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/** A Kanban column, with the win probability shown on the board. */
@Entity
@Table(name = "pipeline_stages")
@Getter
@Setter
public class PipelineStage extends TenantEntity {

    public enum StageType { OPEN, WON, LOST }

    @Column(name = "pipeline_id", nullable = false)
    private Long pipelineId;

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 100;

    @Column(name = "probability", nullable = false)
    private int probability = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "stage_type", nullable = false, length = 20)
    private StageType stageType = StageType.OPEN;

    public boolean isClosed() {
        return stageType != StageType.OPEN;
    }
}
