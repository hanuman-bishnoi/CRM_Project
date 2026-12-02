package com.agency.crm.prescription.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Table(name = "prescription_items")
@Getter
@Setter
public class PrescriptionItem extends TenantEntity {

    @Column(name = "prescription_id", nullable = false)
    private Long prescriptionId;

    /** Null until the pharmacist maps the handwritten name to a catalog medicine. */
    @Column(name = "medicine_id")
    private Long medicineId;

    @Column(name = "medicine_name_raw", nullable = false, length = 200)
    private String medicineNameRaw;

    @Column(name = "strength", length = 60)
    private String strength;

    @Column(name = "form", length = 40)
    private String form;

    @Column(name = "dosage", length = 120)
    private String dosage;

    @Column(name = "frequency", length = 60)
    private String frequency;

    @Column(name = "duration_days")
    private Integer durationDays;

    @Column(name = "quantity", precision = 10, scale = 2)
    private BigDecimal quantity;

    @Column(name = "instructions", length = 300)
    private String instructions;

    @Column(name = "is_substitutable", nullable = false)
    private boolean substitutable = true;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = false;

    @Column(name = "verification_note", length = 300)
    private String verificationNote;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 1;
}
