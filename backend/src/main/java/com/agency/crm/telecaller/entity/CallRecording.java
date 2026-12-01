package com.agency.crm.telecaller.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * A recording file uploaded from the agent's phone. Playback and download are
 * permission-checked and audited (blueprint 7.2, 7.6).
 */
@Entity
@Table(name = "call_recordings")
@Getter
@Setter
public class CallRecording extends TenantEntity {

    @Column(name = "file_id", nullable = false)
    private Long fileId;

    @Column(name = "original_name", length = 255)
    private String originalName;

    @Column(name = "mime_type", length = 80)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "duration_sec")
    private Integer durationSec;

    @Column(name = "checksum_sha256", length = 64)
    private String checksumSha256;

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();

    /** India: the customer must be told the call is recorded. */
    @Column(name = "consent_captured", nullable = false)
    private boolean consentCaptured = false;

    @Column(name = "archived_at")
    private Instant archivedAt;
}
