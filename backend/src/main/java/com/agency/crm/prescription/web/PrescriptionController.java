package com.agency.crm.prescription.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionItemRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.PrescriptionResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.QueueItem;
import com.agency.crm.prescription.dto.PrescriptionDtos.RxCheckResult;
import com.agency.crm.prescription.dto.PrescriptionDtos.StatusHistoryItem;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerificationContext;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerificationResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.VerifyRequest;
import com.agency.crm.prescription.entity.Prescription;
import com.agency.crm.prescription.service.PrescriptionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;

@RestController
@RequestMapping("/api/v1/prescriptions")
@RequiredArgsConstructor
@Tag(name = "Prescriptions", description = "Upload, pharmacist verification and the Rx gate")
public class PrescriptionController {

    private final PrescriptionService prescriptionService;

    @PostMapping(consumes = {MediaType.MULTIPART_FORM_DATA_VALUE})
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PRESCRIPTION_UPLOAD')")
    @Operation(summary = "Upload a prescription with its image or PDF")
    public PrescriptionResponse uploadWithFile(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @Valid @RequestPart("meta") PrescriptionRequest meta) {
        return prescriptionService.upload(meta, file);
    }

    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PRESCRIPTION_CREATE')")
    @Operation(summary = "Record a prescription without a new file",
            description = "Use this for an e-prescription, or when the file was uploaded separately.")
    public PrescriptionResponse create(@Valid @RequestBody PrescriptionRequest request) {
        return prescriptionService.upload(request, null);
    }

    @GetMapping("/queue")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VERIFY')")
    @Operation(summary = "Pharmacist review queue, oldest first")
    public PageResponse<QueueItem> queue(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(prescriptionService.queue(pageable));
    }

    @GetMapping("/pending-count")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public ActionResponse pendingCount() {
        return ActionResponse.ok(String.valueOf(prescriptionService.pendingCount()));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public PageResponse<PrescriptionResponse> byStatus(
            @RequestParam Prescription.Status status,
            @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(prescriptionService.byStatus(status, pageable));
    }

    @GetMapping("/patient/{patientId}")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public PageResponse<PrescriptionResponse> forPatient(@PathVariable Long patientId,
                                                         @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(prescriptionService.forPatient(patientId, pageable));
    }

    @GetMapping("/patient/{patientId}/valid")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    @Operation(summary = "Approved, unexpired prescriptions for the order screen")
    public List<PrescriptionResponse> validForPatient(@PathVariable Long patientId) {
        return prescriptionService.validFor(patientId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public PrescriptionResponse get(@PathVariable Long id) {
        return prescriptionService.get(id);
    }

    @GetMapping("/{id}/file")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VERIFY') or principal.admin")
    public ResponseEntity<InputStreamResource> downloadFile(@PathVariable Long id) {
        var file = prescriptionService.downloadFile(id);
        var metadata = file.metadata();
        String disposition = ContentDisposition.attachment()
                .filename(metadata.getOriginalName(), StandardCharsets.UTF_8).build().toString();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition)
                .contentType(MediaType.parseMediaType(metadata.getMimeType()))
                .contentLength(metadata.getSizeBytes())
                .body(new InputStreamResource(file.content()));
    }

    @GetMapping("/{id}/verification-context")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VERIFY')")
    @Operation(summary = "Review screen data: items, allergy warnings, schedule warnings, stock")
    public VerificationContext verificationContext(@PathVariable Long id) {
        return prescriptionService.verificationContext(id);
    }

    @PutMapping("/{id}/items")
    @PreAuthorize("hasAuthority('PRESCRIPTION_EDIT')")
    @Operation(summary = "Replace the medicine lines read off the prescription")
    public PrescriptionResponse updateItems(@PathVariable Long id,
                                            @Valid @RequestBody List<PrescriptionItemRequest> items) {
        return prescriptionService.updateItems(id, items);
    }

    @PatchMapping("/{id}/claim")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VERIFY')")
    @Operation(summary = "Mark as under review when a pharmacist picks it up")
    public PrescriptionResponse claim(@PathVariable Long id) {
        return prescriptionService.claimForReview(id);
    }

    @PatchMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VERIFY')")
    @Operation(summary = "Approve, reject or ask for clarification",
            description = "Approval requires every line to be verified. A rejection or "
                    + "clarification needs a reason.")
    public PrescriptionResponse verify(@PathVariable Long id, @Valid @RequestBody VerifyRequest request) {
        return prescriptionService.verify(id, request);
    }

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public List<StatusHistoryItem> history(@PathVariable Long id) {
        return prescriptionService.history(id);
    }

    @GetMapping("/{id}/verifications")
    @PreAuthorize("hasAuthority('PRESCRIPTION_VIEW')")
    public List<VerificationResponse> verifications(@PathVariable Long id) {
        return prescriptionService.verifications(id);
    }

    @GetMapping("/rx-check")
    @PreAuthorize("hasAuthority('ORDER_CREATE')")
    @Operation(summary = "Rx gate check used by the order screen",
            description = "Reports whether the basket can be ordered, and which medicines are "
                    + "blocked for want of a verified prescription.")
    public RxCheckResult rxCheck(@RequestParam Long patientId,
                                 @RequestParam(required = false) Long prescriptionId,
                                 @RequestParam List<Long> medicineIds) {
        return prescriptionService.checkRxGate(patientId, prescriptionId, medicineIds);
    }
}
