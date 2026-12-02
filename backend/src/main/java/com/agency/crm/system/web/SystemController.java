package com.agency.crm.system.web;

import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.SystemSetting;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.system.service.SettingsService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SystemController {
    private final SettingsService settings;
    private final AuditService audit;
    private final FileService files;
    private final PatientService patients;
    private final DataScopeResolver scopes;

    @GetMapping("/system/settings")
    @PreAuthorize("hasAuthority('SETTING_VIEW') and principal.admin")
    public List<SystemSetting> settings(@RequestParam(required = false) String category) {
        return category == null ? settings.listAll() : settings.listByCategory(category);
    }

    @PutMapping("/system/settings/{key}")
    @PreAuthorize("hasAuthority('SETTING_EDIT') and principal.admin")
    public SystemSetting updateSetting(@PathVariable String key, @Valid @RequestBody SettingUpdate request) {
        return settings.update(key, request.value());
    }

    @GetMapping("/system/audit-logs")
    @PreAuthorize("hasAuthority('AUDIT_VIEW') and principal.admin")
    public PageResponse<AuditLog> auditLogs(@RequestParam(required = false) String entity,
            @RequestParam(required = false) Long userId, @RequestParam(required = false) AuditLog.Action action,
            @RequestParam(required = false) Instant from, @RequestParam(required = false) Instant to,
            @RequestParam(defaultValue = "false") boolean sensitiveOnly,
            @PageableDefault(sort = "createdAt", direction = Sort.Direction.DESC) Pageable page) {
        return PageResponse.of(audit.search(entity, userId, action, from, to, sensitiveOnly, page));
    }

    @GetMapping("/patients/{patientId}/access-log")
    @PreAuthorize("hasAuthority('AUDIT_VIEW') and hasAuthority('PATIENT_VIEW')")
    public PageResponse<AccessEntry> patientAccess(@PathVariable Long patientId, @PageableDefault Pageable page) {
        scopes.assertCanAccessOwner(patients.getEntity(patientId).getAssignedTo());
        var result = audit.patientAccessTrail(patientId, page);
        audit.recordSensitive("Patient", patientId, AuditLog.Action.VIEW_SENSITIVE, "Viewed patient access log");
        return PageResponse.of(result, AccessEntry::from);
    }

    @GetMapping("/system/files/{id}/download")
    @PreAuthorize("hasAuthority('FILE_VIEW') and principal.admin")
    public ResponseEntity<InputStreamResource> download(@PathVariable Long id) {
        FileService.FileContent file = files.download(id);
        String disposition = ContentDisposition.attachment()
                .filename(file.metadata().getOriginalName(), StandardCharsets.UTF_8).build().toString();
        audit.recordSensitive("FileUpload", id, AuditLog.Action.DOWNLOAD, "Downloaded file through system admin");
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .contentLength(file.metadata().getSizeBytes())
                .body(new InputStreamResource(file.content()));
    }

    public record SettingUpdate(@NotNull @Size(max = 20000) String value) {}

    public record AccessEntry(Long id, Long userId, String userName, AuditLog.Action action,
                              String resource, Instant accessedAt) {
        static AccessEntry from(AuditLog entry) {
            return new AccessEntry(entry.getId(), entry.getUserId(), entry.getUserName(), entry.getAction(),
                    entry.getEntity(), entry.getCreatedAt());
        }
    }
}
