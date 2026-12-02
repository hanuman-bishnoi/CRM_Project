package com.agency.crm.reports.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.reports.entity.SavedReport;
import com.agency.crm.reports.service.SavedReportService;
import com.agency.crm.reports.service.SavedReportService.SaveRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/reports/saved")
@RequiredArgsConstructor
public class SavedReportController {
    private final SavedReportService reports;

    @GetMapping
    @PreAuthorize("hasAuthority('SAVED_REPORT_VIEW')")
    public PageResponse<SavedReport> list(@PageableDefault(sort = "id", direction = Sort.Direction.DESC) Pageable page) {
        return PageResponse.of(reports.list(page));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('SAVED_REPORT_VIEW')")
    public SavedReport get(@PathVariable Long id) {
        return reports.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SAVED_REPORT_CREATE')")
    public SavedReport create(@Valid @RequestBody SaveRequest request) {
        return reports.save(null, request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('SAVED_REPORT_EDIT')")
    public SavedReport update(@PathVariable Long id, @Valid @RequestBody SaveRequest request) {
        return reports.save(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SAVED_REPORT_DELETE')")
    public void delete(@PathVariable Long id) {
        reports.delete(id);
    }

    @PostMapping("/{id}/run")
    @PreAuthorize("hasAuthority('SAVED_REPORT_VIEW')")
    public Object run(@PathVariable Long id) {
        return reports.run(id);
    }
}
