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

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** A patient, usually created by converting a lead (blueprint module 11). */
@Entity
@Table(name = "patients")
@Getter
@Setter
public class Patient extends TenantEntity {

    public enum Gender { MALE, FEMALE, OTHER }

    public enum Status { ACTIVE, INACTIVE, BLOCKED, DECEASED }

    @Column(name = "patient_code", nullable = false, length = 40)
    private String patientCode;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "alt_phone", length = 20)
    private String altPhone;

    @Column(name = "email", length = 150)
    private String email;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", length = 10)
    private Gender gender;

    @Column(name = "date_of_birth")
    private LocalDate dateOfBirth;

    @Column(name = "age_years")
    private Integer ageYears;

    @Column(name = "blood_group", length = 5)
    private String bloodGroup;

    @Column(name = "height_cm", precision = 5, scale = 1)
    private BigDecimal heightCm;

    @Column(name = "weight_kg", precision = 5, scale = 1)
    private BigDecimal weightKg;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "primary_address_id")
    private Long primaryAddressId;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "is_chronic", nullable = false)
    private boolean chronic = false;

    @Column(name = "chronic_summary", length = 300)
    private String chronicSummary;

    @Column(name = "preferred_language", nullable = false, length = 20)
    private String preferredLanguage = "EN";

    @Column(name = "preferred_call_time", length = 40)
    private String preferredCallTime;

    /** Free-text clinical notes: sensitive, so encrypted at rest. */
    @Convert(converter = AesStringConverter.class)
    @Column(name = "notes_enc", columnDefinition = "text")
    private String notes;

    @Column(name = "total_orders", nullable = false)
    private int totalOrders = 0;

    @Column(name = "lifetime_value", nullable = false, precision = 14, scale = 2)
    private BigDecimal lifetimeValue = BigDecimal.ZERO;

    @Column(name = "last_order_at")
    private Instant lastOrderAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    public boolean canOrder() {
        return status == Status.ACTIVE;
    }
}
