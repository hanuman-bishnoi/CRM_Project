package com.agency.crm.delivery.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/** Proof of delivery: photo, signature or an OTP note. Optional in V1. */
@Entity
@Table(name = "delivery_proofs")
@Getter
@Setter
public class DeliveryProof extends TenantEntity {

    public enum ProofType { PHOTO, SIGNATURE, OTP_NOTE, ID_CHECK }

    @Column(name = "shipment_id", nullable = false)
    private Long shipmentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "proof_type", nullable = false, length = 20)
    private ProofType proofType;

    @Column(name = "file_id")
    private Long fileId;

    /** Base64 PNG from the signature pad, when no file was uploaded. */
    @Column(name = "signature_data", columnDefinition = "text")
    private String signatureData;

    @Column(name = "received_by_name", length = 150)
    private String receivedByName;

    @Column(name = "relation", length = 40)
    private String relation;

    @Column(name = "captured_at", nullable = false)
    private Instant capturedAt = Instant.now();

    @Column(name = "captured_by")
    private Long capturedBy;

    @Column(name = "latitude", precision = 10, scale = 7)
    private BigDecimal latitude;

    @Column(name = "longitude", precision = 10, scale = 7)
    private BigDecimal longitude;

    @Column(name = "notes", length = 300)
    private String notes;
}
