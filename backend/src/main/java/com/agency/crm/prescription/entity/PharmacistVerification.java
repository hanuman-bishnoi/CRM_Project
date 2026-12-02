package com.agency.crm.prescription.entity;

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
 * One pharmacist decision on a prescription. Kept as its own row so the full
 * verification history survives, including clarification rounds.
 */
@Entity
@Table(name = "pharmacist_verifications")
@Getter
@Setter
public class PharmacistVerification extends TenantEntity {

    public enum Decision { APPROVED, REJECTED, CLARIFICATION_REQUESTED }

    @Column(name = "prescription_id", nullable = false)
    private Long prescriptionId;

    @Column(name = "pharmacist_id", nullable = false)
    private Long pharmacistId;

    /** Registration number of the pharmacist who signed off. */
    @Column(name = "pharmacist_reg_no", length = 60)
    private String pharmacistRegNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 20)
    private Decision decision;

    @Column(name = "reason", columnDefinition = "text")
    private String reason;

    @Column(name = "checked_items", nullable = false)
    private int checkedItems = 0;

    @Column(name = "flagged_interactions", columnDefinition = "text")
    private String flaggedInteractions;

    @Column(name = "allergy_conflict_found", nullable = false)
    private boolean allergyConflictFound = false;

    @Column(name = "time_taken_seconds")
    private Integer timeTakenSeconds;

    @Column(name = "decided_at", nullable = false)
    private Instant decidedAt = Instant.now();
}
