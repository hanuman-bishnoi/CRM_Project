package com.agency.crm.prescription.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.prescription.dto.PrescriptionDtos.DoctorRequest;
import com.agency.crm.prescription.dto.PrescriptionDtos.DoctorResponse;
import com.agency.crm.prescription.service.DoctorService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/doctors")
@RequiredArgsConstructor
@Tag(name = "Doctors", description = "Doctor master and e-prescribe rights")
public class DoctorController {

    private final DoctorService doctorService;

    @GetMapping
    @PreAuthorize("hasAuthority('DOCTOR_VIEW')")
    public PageResponse<DoctorResponse> list(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(doctorService.list(pageable));
    }

    @GetMapping("/active")
    @PreAuthorize("hasAuthority('DOCTOR_VIEW')")
    public List<DoctorResponse> active() {
        return doctorService.activeDoctors();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('DOCTOR_VIEW')")
    public DoctorResponse get(@PathVariable Long id) {
        return doctorService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DOCTOR_CREATE')")
    @Operation(summary = "Add a doctor",
            description = "e-prescribe rights are off until the registration is verified.")
    public DoctorResponse create(@Valid @RequestBody DoctorRequest request) {
        return doctorService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('DOCTOR_EDIT')")
    public DoctorResponse update(@PathVariable Long id, @Valid @RequestBody DoctorRequest request) {
        return doctorService.update(id, request);
    }

    @PatchMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('DOCTOR_EDIT')")
    @Operation(summary = "Verify the registration and optionally allow e-prescriptions")
    public DoctorResponse verify(@PathVariable Long id,
                                 @RequestParam(defaultValue = "false") boolean allowEPrescribe) {
        return doctorService.verify(id, allowEPrescribe);
    }
}
