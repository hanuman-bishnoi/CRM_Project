package com.agency.crm.telecaller.entity;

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

import java.time.LocalDate;

/** A batch of leads handed to telecallers. No auto-dialling in V1. */
@Entity
@Table(name = "call_campaigns")
@Getter
@Setter
public class CallCampaign extends TenantEntity {

    public enum Status { DRAFT, ACTIVE, PAUSED, COMPLETED, CANCELLED }

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "description", length = 400)
    private String description;

    @Column(name = "script_id")
    private Long scriptId;

    @Column(name = "team_id")
    private Long teamId;

    @Column(name = "target_calls")
    private Integer targetCalls;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.DRAFT;

    /** The lead filter the campaign was built from, kept for traceability. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "filter_json", columnDefinition = "jsonb")
    private String filterJson;

    @Column(name = "total_leads", nullable = false)
    private int totalLeads = 0;

    @Column(name = "called_leads", nullable = false)
    private int calledLeads = 0;

    @Column(name = "connected_leads", nullable = false)
    private int connectedLeads = 0;
}
