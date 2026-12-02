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

/**
 * Allergies. When linked to a salt, prescription verification can warn the
 * pharmacist about a conflicting medicine.
 */
@Entity
@Table(name = "patient_allergies")
@Getter
@Setter
public class PatientAllergy extends TenantEntity {

    public enum AllergyType { DRUG, FOOD, ENVIRONMENTAL, OTHER }

    public enum Severity { MILD, MODERATE, SEVERE, LIFE_THREATENING }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "allergen_enc", nullable = false, length = 400)
    private String allergen;

    @Enumerated(EnumType.STRING)
    @Column(name = "allergy_type", nullable = false, length = 20)
    private AllergyType allergyType = AllergyType.DRUG;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "reaction_enc", length = 400)
    private String reaction;

    @Enumerated(EnumType.STRING)
    @Column(name = "severity", nullable = false, length = 20)
    private Severity severity = Severity.MODERATE;

    /** Links the allergy to a salt so conflicts can be detected automatically. */
    @Column(name = "salt_id")
    private Long saltId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    @Column(name = "recorded_by")
    private Long recordedBy;
}
