package com.agency.crm.support.entity;

import com.agency.crm.common.crypto.AesStringConverter;
import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Pharmacovigilance record of a side effect. Kept for legal retention, so it is
 * closed rather than deleted, and the database blocks hard deletes.
 */
@Entity
@Table(name = "adverse_event_reports")
@Getter
@Setter
public class AdverseEventReport extends TenantEntity {

    public enum Severity { MILD, MODERATE, SEVERE, LIFE_THREATENING, FATAL }

    public enum Outcome { RECOVERED, RECOVERING, NOT_RECOVERED, FATAL, UNKNOWN }

    public enum ReporterType { PATIENT, PHARMACIST, DOCTOR, TELECALLER, FAMILY }

    public enum Status { REPORTED, UNDER_REVIEW, ESCALATED, CLOSED }

    @Column(name = "report_no", nullable = false, length = 40)
    private String reportNo;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "medicine_id")
    private Long medicineId;

    @Column(name = "batch_id")
    private Long batchId;

    @Column(name = "reported_on", nullable = false)
    private LocalDate reportedOn = LocalDate.now();

    @Column(name = "event_date")
    private LocalDate eventDate;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "reaction_description_enc", nullable = false, columnDefinition = "text")
    private String reactionDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 20)
    private Severity severity;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", length = 30)
    private Outcome outcome;

    @Column(name = "hospitalization_required", nullable = false)
    private boolean hospitalizationRequired = false;

    @Column(name = "concomitant_medicines", columnDefinition = "text")
    private String concomitantMedicines;

    @Enumerated(EnumType.STRING)
    @Column(name = "reporter_type", nullable = false, length = 20)
    private ReporterType reporterType = ReporterType.PATIENT;

    @Column(name = "reporter_name", length = 150)
    private String reporterName;

    @Column(name = "reporter_contact", length = 100)
    private String reporterContact;

    @Column(name = "reported_to_authority", nullable = false)
    private boolean reportedToAuthority = false;

    @Column(name = "authority_name", length = 150)
    private String authorityName;

    @Column(name = "authority_ref_no", length = 80)
    private String authorityRefNo;

    @Column(name = "reported_to_authority_on")
    private LocalDate reportedToAuthorityOn;

    @Column(name = "action_taken", columnDefinition = "text")
    private String actionTaken;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.REPORTED;

    @Column(name = "reviewed_by")
    private Long reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;
}
