package com.agency.crm.prescription.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Doctor master. Only a doctor with {@code canEPrescribe} may write an
 * e-prescription; a telecaller never can (blueprint 7.8).
 */
@Entity
@Table(name = "doctors")
@Getter
@Setter
public class Doctor extends TenantEntity {

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Column(name = "registration_no", nullable = false, length = 60)
    private String registrationNo;

    @Column(name = "registration_council", length = 120)
    private String registrationCouncil;

    @Column(name = "qualification", length = 200)
    private String qualification;

    @Column(name = "speciality", length = 120)
    private String speciality;

    @Column(name = "phone", length = 20)
    private String phone;

    @Column(name = "email", length = 150)
    private String email;

    @Column(name = "clinic_name", length = 180)
    private String clinicName;

    @Column(name = "clinic_address", length = 300)
    private String clinicAddress;

    @Column(name = "city", length = 80)
    private String city;

    @Column(name = "state", length = 80)
    private String state;

    @Column(name = "consultation_fee", precision = 10, scale = 2)
    private BigDecimal consultationFee = BigDecimal.ZERO;

    @Column(name = "payout_percent", precision = 5, scale = 2)
    private BigDecimal payoutPercent = BigDecimal.ZERO;

    @Column(name = "is_internal", nullable = false)
    private boolean internal = false;

    @Column(name = "can_e_prescribe", nullable = false)
    private boolean canEPrescribe = false;

    @Column(name = "signature_file_id")
    private Long signatureFileId;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = false;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
