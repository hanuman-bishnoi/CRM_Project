package com.agency.crm.reports.web;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.excel.ExcelService.Column;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.reports.service.DailyMisService;
import com.agency.crm.reports.service.DailyMisService.Report;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/reports/daily-mis")
@RequiredArgsConstructor
public class DailyMisController {
    private final DailyMisService mis;
    private final ExcelService excel;
    private final PdfService pdf;

    @GetMapping
    @PreAuthorize("hasAuthority('MIS_VIEW')")
    public Report get(@RequestParam(required = false) LocalDate date,
                      @RequestParam(required = false) Long branchId,
                      @RequestParam(required = false) Long teamId) {
        return mis.report(date, branchId, teamId);
    }

    @GetMapping("/excel")
    @PreAuthorize("hasAuthority('MIS_EXPORT')")
    public ResponseEntity<byte[]> excel(@RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) Long branchId, @RequestParam(required = false) Long teamId) {
        Report report = mis.report(date, branchId, teamId);
        var columns = List.of(new Column<Map.Entry<String, Object>>("Metric", Map.Entry::getKey),
                new Column<Map.Entry<String, Object>>("Value", Map.Entry::getValue));
        byte[] workbook = excel.write("Daily MIS", columns, metrics(report).entrySet());
        return download(report, workbook, "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    @GetMapping("/pdf")
    @PreAuthorize("hasAuthority('MIS_EXPORT')")
    public ResponseEntity<byte[]> pdf(@RequestParam(required = false) LocalDate date,
            @RequestParam(required = false) Long branchId, @RequestParam(required = false) Long teamId) {
        Report report = mis.report(date, branchId, teamId);
        byte[] document = pdf.render("daily-mis", Map.of("date", report.date(), "metrics", metrics(report)));
        return download(report, document, "pdf", "application/pdf");
    }

    private Map<String, Object> metrics(Report report) {
        Map<String, Object> metrics = new LinkedHashMap<>();
        report.metrics().fields().forEachRemaining(entry -> {
            JsonNode value = entry.getValue();
            if (!value.isNull()) {
                metrics.put(entry.getKey(), value.isNumber() ? value.numberValue() : value.asText());
            }
        });
        return metrics;
    }

    private ResponseEntity<byte[]> download(Report report, byte[] bytes, String extension, String mediaType) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(mediaType))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=daily-mis-" + report.date() + "." + extension)
                .body(bytes);
    }
}
