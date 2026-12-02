package com.agency.crm.support.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.support.dto.ComplianceDtos.*;
import com.agency.crm.support.entity.AdverseEventReport;
import com.agency.crm.support.entity.DrugLicense;
import com.agency.crm.support.service.ComplianceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/support")
@RequiredArgsConstructor
public class ComplianceController {
    private final ComplianceService compliance;

    @GetMapping("/adverse-events")
    @PreAuthorize("hasAuthority('ADVERSE_EVENT_VIEW')")
    public PageResponse<AdverseEventReport> events(@RequestParam(required = false) AdverseEventReport.Status status,
                                                  @PageableDefault(sort = "id") Pageable page) {
        return PageResponse.of(compliance.events(status, page));
    }

    @GetMapping("/adverse-events/{id}")
    @PreAuthorize("hasAuthority('ADVERSE_EVENT_VIEW')")
    public AdverseEventReport event(@PathVariable Long id) {
        return compliance.event(id);
    }

    @PostMapping("/adverse-events")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ADVERSE_EVENT_CREATE')")
    public AdverseEventReport createEvent(@Valid @RequestBody AdverseEventRequest request) {
        return compliance.createEvent(request);
    }

    @PatchMapping("/adverse-events/{id}/review")
    @PreAuthorize("hasAuthority('ADVERSE_EVENT_EDIT')")
    public AdverseEventReport review(@PathVariable Long id, @Valid @RequestBody AdverseEventReview request) {
        return compliance.review(id, request);
    }

    @GetMapping("/licenses")
    @PreAuthorize("hasAuthority('LICENSE_VIEW')")
    public PageResponse<DrugLicense> licenses(@RequestParam(required = false) DrugLicense.Status status,
                                              @PageableDefault(sort = "id") Pageable page) {
        return PageResponse.of(compliance.licenses(status, page));
    }

    @GetMapping("/licenses/{id}")
    @PreAuthorize("hasAuthority('LICENSE_VIEW')")
    public DrugLicense license(@PathVariable Long id) {
        return compliance.license(id);
    }

    @PostMapping("/licenses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('LICENSE_CREATE')")
    public DrugLicense createLicense(@Valid @RequestBody LicenseRequest request) {
        return compliance.saveLicense(null, request);
    }

    @PutMapping("/licenses/{id}")
    @PreAuthorize("hasAuthority('LICENSE_EDIT')")
    public DrugLicense updateLicense(@PathVariable Long id, @Valid @RequestBody LicenseRequest request) {
        return compliance.saveLicense(id, request);
    }
}
