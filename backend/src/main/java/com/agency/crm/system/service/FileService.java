package com.agency.crm.system.service;

import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.repository.FileUploadRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;
import java.util.List;

/** Upload, download and retention for every file in the system. */
@Service
@RequiredArgsConstructor
@Slf4j
public class FileService {

    private final FileUploadRepository fileUploadRepository;
    private final StorageService storageService;
    private final FileValidator fileValidator;
    private final AuditService auditService;

    @Transactional
    public FileUpload upload(MultipartFile file, FileUpload.Category category,
                             String refType, Long refId) {
        FileValidator.ValidatedFile validated = fileValidator.validate(file, category);
        Long tenantId = TenantContext.require();

        String storageKey = storageService.buildKey(tenantId, category.name(), validated.extension());
        try (InputStream content = file.getInputStream()) {
            storageService.store(content, storageKey);
        } catch (IOException ex) {
            throw new IllegalStateException("Upload failed", ex);
        }

        FileUpload upload = new FileUpload();
        upload.setStorageKey(storageKey);
        upload.setOriginalName(sanitizeName(file.getOriginalFilename(), validated.extension()));
        upload.setExtension(validated.extension());
        upload.setMimeType(validated.mimeType());
        upload.setSizeBytes(validated.sizeBytes());
        upload.setChecksumSha256(validated.checksumSha256());
        upload.setCategory(category);
        upload.setRefType(refType);
        upload.setRefId(refId);
        upload.setUploadedBy(SecurityUtils.currentUserId());
        upload.setPurgeAfter(retentionFor(category));

        FileUpload saved = fileUploadRepository.save(upload);
        log.debug("Stored file {} ({} bytes) as {}", saved.getId(), saved.getSizeBytes(), storageKey);
        return saved;
    }

    /** Stores bytes the application generated itself (invoice, payslip, export). */
    @Transactional
    public FileUpload storeGenerated(byte[] content, String fileName, String extension, String mimeType,
                                     FileUpload.Category category, String refType, Long refId) {
        Long tenantId = TenantContext.require();
        String storageKey = storageService.buildKey(tenantId, category.name(), extension);
        storageService.store(new java.io.ByteArrayInputStream(content), storageKey);

        FileUpload upload = new FileUpload();
        upload.setStorageKey(storageKey);
        upload.setOriginalName(fileName);
        upload.setExtension(extension);
        upload.setMimeType(mimeType);
        upload.setSizeBytes(content.length);
        upload.setCategory(category);
        upload.setRefType(refType);
        upload.setRefId(refId);
        upload.setUploadedBy(SecurityUtils.currentUserId());
        upload.setPurgeAfter(retentionFor(category));
        return fileUploadRepository.save(upload);
    }

    @Transactional(readOnly = true)
    public FileUpload getMetadata(Long fileId) {
        return fileUploadRepository.findByIdAndDeletedAtIsNull(fileId)
                .orElseThrow(() -> new NotFoundException("File", fileId));
    }

    /**
     * Reads a file's bytes. Callers must already have checked the permission for
     * the owning record; recordings additionally land in the audit log because
     * blueprint 7.6 requires "recording play" to be auditable.
     */
    @Transactional
    public FileContent download(Long fileId) {
        FileUpload upload = getMetadata(fileId);
        if (!storageService.exists(upload.getStorageKey())) {
            throw new NotFoundException("File bytes for " + fileId + " are missing from storage");
        }
        fileUploadRepository.incrementDownloadCount(fileId);

        if (upload.getCategory() == FileUpload.Category.RECORDING) {
            auditService.recordSensitive("CallRecording", fileId,
                    AuditLog.Action.RECORDING_PLAY, "Played or downloaded recording file " + fileId);
        } else if (upload.getCategory() == FileUpload.Category.PRESCRIPTION) {
            auditService.recordSensitive("Prescription", upload.getRefId(),
                    AuditLog.Action.DOWNLOAD, "Viewed prescription file " + fileId);
        }

        return new FileContent(upload, storageService.read(upload.getStorageKey()));
    }

    public record FileContent(FileUpload metadata, InputStream content) {
    }

    @Transactional(readOnly = true)
    public List<FileUpload> listFor(String refType, Long refId) {
        return fileUploadRepository.findByRefTypeAndRefIdAndDeletedAtIsNull(refType, refId);
    }

    @Transactional
    public void softDelete(Long fileId) {
        FileUpload upload = getMetadata(fileId);
        upload.softDelete();
        fileUploadRepository.save(upload);
        auditService.record("FileUpload", fileId, AuditLog.Action.DELETE, "Soft deleted file");
    }

    /** Used by the nightly cleanup job. */
    @Transactional
    public int purgeExpired(LocalDate asOf) {
        List<FileUpload> due = fileUploadRepository.findByPurgeAfterBeforeAndDeletedAtIsNull(asOf);
        int purged = 0;
        for (FileUpload upload : due) {
            if (isLegallyRetained(upload)) {
                continue;
            }
            storageService.delete(upload.getStorageKey());
            upload.softDelete();
            fileUploadRepository.save(upload);
            purged++;
        }
        return purged;
    }

    /**
     * Invoices, prescriptions and compliance documents must survive the legal
     * retention period, so the cleanup job never touches them (blueprint 7.8).
     */
    private boolean isLegallyRetained(FileUpload upload) {
        return switch (upload.getCategory()) {
            case INVOICE, PRESCRIPTION, POLICY -> true;
            default -> false;
        };
    }

    private LocalDate retentionFor(FileUpload.Category category) {
        return switch (category) {
            case RECORDING -> LocalDate.now().plusDays(90);
            case IMPORT, EXPORT -> LocalDate.now().plusDays(30);
            case CHAT -> LocalDate.now().plusDays(365);
            default -> null;
        };
    }

    private String sanitizeName(String original, String extension) {
        if (original == null || original.isBlank()) {
            return "upload." + extension;
        }
        String name = original.replaceAll("[\\\\/:*?\"<>|]", "_").trim();
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    @Transactional(readOnly = true)
    public long totalStorageBytes() {
        return fileUploadRepository.totalStorageBytes();
    }
}
