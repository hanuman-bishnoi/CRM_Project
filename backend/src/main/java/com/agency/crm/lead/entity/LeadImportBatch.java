package com.agency.crm.lead.entity;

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

import java.time.Instant;

/** One Excel/CSV upload: mapping, counts and the downloadable error report. */
@Entity
@Table(name = "lead_import_batches")
@Getter
@Setter
public class LeadImportBatch extends TenantEntity {

    public enum Status { PENDING, MAPPING, VALIDATING, PROCESSING, COMPLETED, FAILED }

    public enum AssignMode { NONE, ROUND_ROBIN, SINGLE_USER }

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "file_id")
    private Long fileId;

    @Column(name = "total_rows", nullable = false)
    private int totalRows = 0;

    @Column(name = "success_rows", nullable = false)
    private int successRows = 0;

    @Column(name = "failed_rows", nullable = false)
    private int failedRows = 0;

    @Column(name = "duplicate_rows", nullable = false)
    private int duplicateRows = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    /** JSON map of spreadsheet column name to lead field. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "column_mapping", columnDefinition = "jsonb")
    private String columnMapping;

    @Column(name = "default_source_id")
    private Long defaultSourceId;

    @Column(name = "assign_to_team_id")
    private Long assignToTeamId;

    @Enumerated(EnumType.STRING)
    @Column(name = "assign_mode", nullable = false, length = 20)
    private AssignMode assignMode = AssignMode.NONE;

    @Column(name = "assign_user_id")
    private Long assignUserId;

    @Column(name = "error_report_file_id")
    private Long errorReportFileId;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "finished_at")
    private Instant finishedAt;
}
