package com.agency.crm.prescription.entity;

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
 * An uploaded or electronically issued prescription.
 *
 * <p>An order for a Schedule H / H1 medicine cannot proceed unless a
 * prescription here is APPROVED and still valid (blueprint module 12 and 7.8).
 */
@Entity
@Table(name = "prescriptions")
@Getter
@Setter
public class Prescription extends TenantEntity {

    public enum Source { UPLOAD, E_PRESCRIPTION }

    public enum UploadChannel { PATIENT, TELECALLER, DOCTOR, SUPPORT }

    public enum Status {
        UPLOADED, UNDER_REVIEW, APPROVED, REJECTED, EXPIRED, CLARIFICATION_NEEDED
    }

    @Column(name = "prescription_no", nullable = false, length = 40)
    private String prescriptionNo;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "family_member_id")
    private Long familyMemberId;

    @Column(name = "doctor_id")
    private Long doctorId;

    /** Free-text doctor details when the doctor is not in the master. */
    @Column(name = "doctor_name_raw", length = 150)
    private String doctorNameRaw;

    @Column(name = "doctor_reg_no_raw", length = 60)
    private String doctorRegNoRaw;

    @Column(name = "clinic_name_raw", length = 180)
    private String clinicNameRaw;

    @Column(name = "file_id")
    private Long fileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private Source source = Source.UPLOAD;

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "upload_channel", nullable = false, length = 20)
    private UploadChannel uploadChannel = UploadChannel.TELECALLER;

    @Column(name = "issued_on")
    private LocalDate issuedOn;

    @Column(name = "valid_till")
    private LocalDate validTill;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "diagnosis_enc", length = 600)
    private String diagnosis;

    @Convert(converter = AesStringConverter.class)
    @Column(name = "notes_enc", columnDefinition = "text")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.UPLOADED;

    @Column(name = "verified_by")
    private Long verifiedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "rejection_reason", columnDefinition = "text")
    private String rejectionReason;

    @Column(name = "has_schedule_h", nullable = false)
    private boolean scheduleH = false;

    @Column(name = "has_schedule_h1", nullable = false)
    private boolean scheduleH1 = false;

    @Column(name = "refills_allowed", nullable = false)
    private int refillsAllowed = 0;

    @Column(name = "refills_used", nullable = false)
    private int refillsUsed = 0;

    public boolean isValidNow() {
        return status == Status.APPROVED
                && (validTill == null || !validTill.isBefore(LocalDate.now()));
    }

    public boolean hasRefillLeft() {
        return refillsUsed < refillsAllowed;
    }

    public boolean isPending() {
        return status == Status.UPLOADED
                || status == Status.UNDER_REVIEW
                || status == Status.CLARIFICATION_NEEDED;
    }
}
