package com.agency.crm.patient.entity;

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

import java.time.LocalDate;

/**
 * Chronic conditions such as diabetes, BP or thyroid.
 *
 * <p>Health data: the name and notes are AES encrypted and every read is
 * written to the audit log (blueprint 7.8).
 */
@Entity
@Table(name = "patient_conditions")
@Getter
@Setter
public class PatientCondition extends TenantEntity {

    public enum Severity { MILD, MODERATE, SEVERE }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "condition_name_enc", nullable = false, length = 400)
    private String conditionName;

    @Column(name = "condition_code", length = 30)
    private String conditionCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", length = 20)
    private Severity severity;

    @Column(name = "diagnosed_on")
    private LocalDate diagnosedOn;

    @Column(name = "is_chronic", nullable = false)
    private boolean chronic = true;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "notes_enc", columnDefinition = "text")
    private String notes;

    @Column(name = "recorded_by")
    private Long recordedBy;
}
