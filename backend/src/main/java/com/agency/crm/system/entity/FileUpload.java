package com.agency.crm.system.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.DynamicUpdate;

import java.time.Instant;
import java.time.LocalDate;

/**
 * Every stored file. The bytes live on a private disk outside the web root; the
 * only way to read them is the permission-checked download endpoint.
 */
@Entity
@Table(name = "file_uploads")
@DynamicUpdate
@Getter
@Setter
public class FileUpload extends TenantEntity {

    public enum Category {
        RECORDING, PRESCRIPTION, DOCUMENT, IMAGE, SELFIE, IMPORT, EXPORT,
        INVOICE, PAYSLIP, QUOTATION, CHAT, POLICY, PROOF, AVATAR, LOGO
    }

    public enum Visibility { PRIVATE, TENANT, PUBLIC_LINK }

    public enum ScanStatus { SKIPPED, PENDING, CLEAN, INFECTED, FAILED }

    @Column(name = "storage_key", nullable = false, length = 400)
    private String storageKey;

    @Column(name = "original_name", nullable = false, length = 255)
    private String originalName;

    @Column(name = "extension", nullable = false, length = 20)
    private String extension;

    @Column(name = "mime_type", nullable = false, length = 120)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "checksum_sha256", length = 64)
    private String checksumSha256;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 40)
    private Category category = Category.DOCUMENT;

    @Enumerated(EnumType.STRING)
    @Column(name = "visibility", nullable = false, length = 20)
    private Visibility visibility = Visibility.PRIVATE;

    @Column(name = "ref_type", length = 40)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "is_encrypted", nullable = false)
    private boolean encrypted = false;

    @Enumerated(EnumType.STRING)
    @Column(name = "scan_status", nullable = false, length = 20)
    private ScanStatus scanStatus = ScanStatus.SKIPPED;

    @Column(name = "download_count", nullable = false)
    private int downloadCount = 0;

    @Column(name = "uploaded_by")
    private Long uploadedBy;

    @Column(name = "archived_at")
    private Instant archivedAt;

    /** Retention: cleanup job removes the bytes after this date. */
    @Column(name = "purge_after")
    private LocalDate purgeAfter;
}
