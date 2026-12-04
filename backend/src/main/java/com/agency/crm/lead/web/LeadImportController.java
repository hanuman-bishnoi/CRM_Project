package com.agency.crm.lead.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportMappingRequest;
import com.agency.crm.lead.dto.LeadDtos.ImportPreviewResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportResultResponse;
import com.agency.crm.lead.dto.LeadDtos.ImportValidationResponse;
import com.agency.crm.lead.entity.LeadImportBatch;
import com.agency.crm.lead.service.LeadImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/leads/import")
@RequiredArgsConstructor
@Tag(name = "Lead import", description = "Excel and CSV import with an error report")
public class LeadImportController {

    private final LeadImportService importService;

    @GetMapping("/template")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    @Operation(summary = "Download the sample import file")
    public ResponseEntity<byte[]> template() {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("lead-import-template.xlsx").build().toString())
                .body(importService.template());
    }

    @GetMapping("/fields")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    @Operation(summary = "Lead fields a column can be mapped to")
    public Map<String, String> mappableFields() {
        return importService.mappableFields();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    @Operation(summary = "Step 1: upload the file and get a preview with a suggested column mapping")
    public ImportPreviewResponse upload(@RequestParam("file") MultipartFile file) {
        return importService.upload(file);
    }

    @PostMapping("/validate")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    public ImportValidationResponse validate(@Valid @RequestBody ImportMappingRequest request) {
        return importService.validate(request);
    }

    @PostMapping("/process")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    @Operation(summary = "Steps 2 to 4: confirm the mapping, validate and import")
    public ImportResultResponse process(@Valid @RequestBody ImportMappingRequest request) {
        return importService.process(request);
    }

    @GetMapping("/{batchId}")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    @Operation(summary = "Result of one import, including the first 50 errors")
    public ImportResultResponse result(@PathVariable Long batchId) {
        return importService.result(batchId);
    }

    @GetMapping("/{batchId}/errors.xlsx")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    public ResponseEntity<InputStreamResource> errorReport(@PathVariable Long batchId) {
        var file = importService.errorReport(batchId);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("import-errors-" + batchId + ".xlsx").build().toString())
                .contentType(MediaType.parseMediaType(file.metadata().getMimeType()))
                .contentLength(file.metadata().getSizeBytes())
                .body(new InputStreamResource(file.content()));
    }

    @GetMapping("/history")
    @PreAuthorize("hasAuthority('LEAD_IMPORT')")
    public PageResponse<ImportBatchSummary> history(@PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(importService.history(pageable), ImportBatchSummary::from);
    }

    public record ImportBatchSummary(
            Long id, String fileName, String status, int totalRows, int successRows,
            int failedRows, int duplicateRows, Long errorReportFileId,
            java.time.Instant createdAt, Long createdBy
    ) {
        static ImportBatchSummary from(LeadImportBatch batch) {
            return new ImportBatchSummary(batch.getId(), batch.getFileName(), batch.getStatus().name(),
                    batch.getTotalRows(), batch.getSuccessRows(), batch.getFailedRows(),
                    batch.getDuplicateRows(), batch.getErrorReportFileId(),
                    batch.getCreatedAt(), batch.getCreatedBy());
        }
    }
}
