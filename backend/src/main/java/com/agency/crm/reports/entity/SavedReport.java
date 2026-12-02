package com.agency.crm.reports.entity;

import com.agency.crm.common.domain.TenantEntity;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;

@Entity
@Table(name = "saved_reports")
@Getter
@Setter
public class SavedReport extends TenantEntity {
    public enum Visibility { PRIVATE, ROLE, TEAM, ALL }

    @Column(nullable = false, length = 150)
    private String name;
    @Column(length = 400)
    private String description;
    @Column(name = "report_type", nullable = false, length = 50)
    private String reportType;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private JsonNode filters;

    @Column(name = "owner_id", nullable = false)
    private Long ownerId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Visibility visibility = Visibility.PRIVATE;
    @Column(name = "shared_role_id")
    private Long sharedRoleId;
    @Column(name = "shared_team_id")
    private Long sharedTeamId;
    @Column(name = "is_default", nullable = false)
    private boolean defaultReport;
    @Column(name = "run_count", nullable = false)
    private int runCount;
    @Column(name = "last_run_at")
    private Instant lastRunAt;
}
