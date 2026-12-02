package com.agency.crm.patient.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * Consent trail required by the DPDP Act 2023: what the patient agreed to, how
 * it was captured, and when it was withdrawn (blueprint 7.8).
 */
@Entity
@Table(name = "patient_consents")
@Getter
@Setter
public class PatientConsent extends TenantEntity {

    public enum ConsentType {
        DATA_PROCESSING, CALL_RECORDING, WHATSAPP_REMINDERS, MARKETING,
        TELECONSULT, DATA_SHARING_DOCTOR
    }

    public enum Channel { VERBAL_CALL, WEB_FORM, PAPER, WHATSAPP, APP }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_type", nullable = false, length = 40)
    private ConsentType consentType;

    @Column(name = "granted", nullable = false)
    private boolean granted;

    @Column(name = "purpose", length = 300)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "channel", nullable = false, length = 20)
    private Channel channel = Channel.VERBAL_CALL;

    @Column(name = "granted_at")
    private Instant grantedAt;

    @Column(name = "withdrawn_at")
    private Instant withdrawnAt;

    @Column(name = "withdrawal_reason", length = 300)
    private String withdrawalReason;

    @Column(name = "recorded_by")
    private Long recordedBy;

    @Column(name = "policy_version", length = 20)
    private String policyVersion;

    @Column(name = "evidence_file_id")
    private Long evidenceFileId;

    public boolean isActive() {
        return granted && withdrawnAt == null;
    }
}
