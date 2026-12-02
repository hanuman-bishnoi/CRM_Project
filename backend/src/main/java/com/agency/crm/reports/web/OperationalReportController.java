package com.agency.crm.reports.web;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.excel.ExcelService.Column;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.reports.service.DailyMisService;
import com.agency.crm.reports.service.OperationalReportService;
import com.agency.crm.reports.service.OperationalReportService.Filters;
import com.agency.crm.reports.service.OperationalReportService.Report;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports")
@RequiredArgsConstructor
public class OperationalReportController {
    private final OperationalReportService reports;
    private final DailyMisService mis;
    private final ExcelService excel;
    private final PdfService pdf;

    @GetMapping("/{type}")
    @PreAuthorize("hasAuthority('REPORT_VIEW')")
    public Report get(@PathVariable String type, @ModelAttribute Filters filters) {
        return reports.run(type, filters);
    }

    @GetMapping("/{type}/export")
    @PreAuthorize("hasAuthority('REPORT_EXPORT')")
    public ResponseEntity<byte[]> export(@PathVariable String type, @ModelAttribute Filters filters,
                                         @RequestParam(defaultValue = "xlsx") String format) {
        Report report = reports.run(type, filters);
        List<String> headers = report.rows().isEmpty() ? List.of() : List.copyOf(report.rows().getFirst().keySet());
        byte[] bytes;
        MediaType mimeType;
        switch (format) {
            case "xlsx" -> {
                var columns = headers.stream().map(key -> new Column<Map<String, Object>>(key,
                        row -> row.get(key))).toList();
                bytes = excel.write("Report", columns, report.rows());
                mimeType = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            }
            case "pdf" -> {
                if (report.rows().size() > 750) {
                    throw new BusinessRuleException("REPORT_PDF_LIMIT", "Choose a shorter range for PDF export");
                }
                bytes = pdf.render("operational-report", Map.of("type", type, "from", report.from(),
                        "through", report.through(), "headers", headers, "rows", report.rows()));
                mimeType = MediaType.APPLICATION_PDF;
            }
            default -> throw new BusinessRuleException("REPORT_FORMAT", "Use xlsx or pdf");
        }
        return ResponseEntity.ok().contentType(mimeType)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=" + type + "." + format)
                .body(bytes);
    }

    @GetMapping("/dashboard")
    @PreAuthorize("hasAuthority('MIS_VIEW')")
    public Dashboard dashboard() {
        var principal = SecurityUtils.requireUser();
        var report = mis.report(null, null, null);
        var metrics = switch (principal.getRoleCode()) {
            case "HR" -> List.of("present", "absent", "late", "onLeave");
            case "PHARMACIST" -> List.of("pendingPrescriptions", "nearExpiry");
            case "INVENTORY_MANAGER" -> List.of("lowStock", "nearExpiry");
            case "BILLING" -> List.of("collected", "cashCollected", "upiCollected", "codPending");
            case "DELIVERY_COORDINATOR" -> List.of("orders", "codPending");
            case "MANAGER", "TEAM_LEADER" -> List.of("calls", "connectedPercent", "followUpsDue",
                    "followUpsDone", "newLeads", "dealsWon", "orders");
            default -> List.<String>of();
        };
        Map<String, JsonNode> values = new LinkedHashMap<>();
        report.metrics().fields().forEachRemaining(entry -> {
            if (metrics.isEmpty() || metrics.contains(entry.getKey())) {
                values.put(entry.getKey(), entry.getValue());
            }
        });
        return new Dashboard(principal.getRoleCode(), report.date(), values);
    }

    public record Dashboard(String role, java.time.LocalDate date, Map<String, JsonNode> metrics) {}
}
