package com.agency.crm.prescription.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.prescription.service.PatientPrescriptionUploadService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
public class PatientPrescriptionUploadController {
    private final PatientPrescriptionUploadService uploads;

    @PostMapping("/api/v1/prescriptions/patient/{id}/upload-link")
    @PreAuthorize("hasAuthority('PRESCRIPTION_UPLOAD')")
    public ResponseEntity<PatientPrescriptionUploadService.UploadLink> issue(@PathVariable Long id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(uploads.issue(id));
    }

    @PostMapping(path = "/api/v1/public/prescription-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ActionResponse> upload(@RequestParam("token") String token,
            @RequestParam("file") MultipartFile file, HttpServletRequest request) {
        uploads.redeem(token, request.getRemoteAddr(), file);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(ActionResponse.ok("Prescription sent for pharmacist review"));
    }
}
