package com.agency.crm.task.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.task.dto.TaskDtos.DailyReportRequest;
import com.agency.crm.task.dto.TaskDtos.DailyReportResponse;
import com.agency.crm.task.dto.TaskDtos.DsrPrefill;
import com.agency.crm.task.dto.TaskDtos.ReviewDsrRequest;
import com.agency.crm.task.entity.DailyReport;
import com.agency.crm.task.service.DailyReportService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/dsr")
@RequiredArgsConstructor
@Tag(name = "Daily report", description = "Daily work report (DSR) with auto-filled activity")
public class DailyReportController {

    private final DailyReportService reportService;

    @GetMapping("/prefill")
    @PreAuthorize("hasAuthority('DSR_CREATE')")
    @Operation(summary = "Auto-filled activity counts for the DSR form",
            description = "Calls, connected, talk time, follow-ups, tasks and orders for the day.")
    public DsrPrefill prefill(@RequestParam(required = false) LocalDate date) {
        return reportService.prefill(date);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DSR_CREATE')")
    @Operation(summary = "Submit the daily report",
            description = "Activity counts are frozen on the row at submit time.")
    public DailyReportResponse submit(@Valid @RequestBody DailyReportRequest request) {
        return reportService.submit(request);
    }

    @GetMapping("/my")
    @PreAuthorize("hasAuthority('DSR_VIEW')")
    public PageResponse<DailyReportResponse> myReports(@PageableDefault(size = 30) Pageable pageable) {
        return PageResponse.of(reportService.myReports(pageable));
    }

    @GetMapping
    @PreAuthorize("hasAuthority('DSR_REVIEW')")
    @Operation(summary = "Review list for managers")
    public PageResponse<DailyReportResponse> list(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) DailyReport.Status status,
            @PageableDefault(size = 30) Pageable pageable) {
        return PageResponse.of(reportService.search(from, to, status, pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('DSR_VIEW')")
    public DailyReportResponse get(@PathVariable Long id) {
        return reportService.get(id);
    }

    @PatchMapping("/{id}/review")
    @PreAuthorize("hasAuthority('DSR_REVIEW')")
    @Operation(summary = "Mark a report reviewed with a manager comment")
    public DailyReportResponse review(@PathVariable Long id,
                                      @Valid @RequestBody ReviewDsrRequest request) {
        return reportService.review(id, request);
    }
}
