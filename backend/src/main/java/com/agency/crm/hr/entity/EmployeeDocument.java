package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "employee_documents")
@Getter
@Setter
public class EmployeeDocument extends TenantEntity {

    public enum DocType {
        AADHAAR, PAN, RESUME, OFFER_LETTER, APPOINTMENT_LETTER, DEGREE,
        EXPERIENCE_LETTER, BANK_PROOF, PHOTO, POLICE_VERIFICATION,
        PHARMACIST_REGISTRATION, MEDICAL_FITNESS, OTHER
    }

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Enumerated(EnumType.STRING)
    @Column(name = "doc_type", nullable = false, length = 40)
    private DocType docType = DocType.OTHER;

    @Column(name = "doc_number", length = 80)
    private String docNumber;

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Column(name = "issued_on")
    private LocalDate issuedOn;

    @Column(name = "expires_on")
    private LocalDate expiresOn;

    @Column(name = "is_verified", nullable = false)
    private boolean verified = false;

    @Column(name = "verified_by")
    private Long verifiedBy;

    @Column(name = "verified_at")
    private Instant verifiedAt;

    @Column(name = "notes", length = 300)
    private String notes;
}
