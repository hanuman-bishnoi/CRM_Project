package com.agency.crm.inventory.web;

import com.agency.crm.common.excel.ExcelService;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.pdf.PdfService;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.inventory.dto.InventoryDtos.AdjustmentRequest;
import com.agency.crm.inventory.dto.InventoryDtos.BatchResponse;
import com.agency.crm.inventory.dto.InventoryDtos.MovementResponse;
import com.agency.crm.inventory.dto.InventoryDtos.RecallBatchRequest;
import com.agency.crm.inventory.dto.InventoryDtos.StockOverview;
import com.agency.crm.inventory.dto.InventoryDtos.StockSummaryItem;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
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

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/inventory")
@RequiredArgsConstructor
@Tag(name = "Inventory", description = "Stock summary, batches, movements and adjustments")
public class InventoryController {

    private final StockService stockService;
    private final ExcelService excelService;
    private final AuditService auditService;
    private final PdfService pdfService;

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Medicine-wise stock summary",
            description = "Totals across every batch and warehouse, with stock value, low-stock "
                    + "flag and 30/60/90 day expiry buckets. Reads the v_stock_summary view.")
    public PageResponse<StockSummaryItem> summary(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String stockStatus,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(stockService.summary(query, categoryId, stockStatus, pageable));
    }

    @GetMapping("/overview")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Stock value, low stock, out of stock and near-expiry counts")
    public StockOverview overview() {
        return stockService.overview();
    }

    @GetMapping("/low-stock")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    public List<StockSummaryItem> lowStock() {
        return stockService.lowStock();
    }

    @GetMapping("/near-expiry")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Medicines with stock expiring within 90 days")
    public List<StockSummaryItem> nearExpiry() {
        return stockService.nearExpiry();
    }

    @GetMapping("/summary/pdf")
    @PreAuthorize("hasAuthority('INVENTORY_EXPORT')")
    public ResponseEntity<byte[]> exportPdf(@RequestParam(required = false) String query,
            @RequestParam(required = false) Long categoryId, @RequestParam(required = false) String stockStatus) {
        var page = stockService.summary(query, categoryId, stockStatus, PageRequest.of(0, 1_000));
        if (page.getTotalElements() > 1_000) {
            throw new BusinessRuleException("STOCK_PDF_LIMIT", "Use a category or search filter for PDF export");
        }
        LocalDate date = LocalDate.now();
        byte[] content = pdfService.render("stock-summary", Map.of("date", date, "items", page.getContent()));
        auditService.record("Inventory", null, AuditLog.Action.EXPORT, "Exported stock summary PDF");
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("stock-summary-" + date + ".pdf").build().toString()).body(content);
    }

    @GetMapping("/batches/expiring")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Batch-level expiry report for a date range")
    public PageResponse<BatchResponse> expiringBatches(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 50) Pageable pageable) {
        LocalDate start = from == null ? LocalDate.now() : from;
        LocalDate end = to == null ? start.plusDays(90) : to;
        return PageResponse.of(stockService.expiringBetween(start, end, pageable));
    }

    @GetMapping("/batches/{medicineId}")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Batches of one medicine, earliest expiry first (FEFO order)")
    public List<BatchResponse> batches(@PathVariable Long medicineId) {
        return stockService.batchesOf(medicineId);
    }

    @GetMapping("/available/{medicineId}")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Sellable quantity, for the order screen")
    public ActionResponse available(@PathVariable Long medicineId) {
        return ActionResponse.ok(String.valueOf(stockService.availableQuantity(medicineId)),
                medicineId);
    }

    @GetMapping("/movements")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    @Operation(summary = "Stock movement ledger")
    public PageResponse<MovementResponse> movements(
            @RequestParam(required = false) Long medicineId,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) String movementType,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(stockService.movements(medicineId, warehouseId, movementType,
                from, to, pageable));
    }

    @PostMapping("/adjustments")
    @PreAuthorize("hasAuthority('INVENTORY_ADJUST')")
    @Operation(summary = "Manual stock adjustment",
            description = "Damage, expiry, correction or opening stock. A reason is required and "
                    + "the change is written to both the movement ledger and the audit log.")
    public MovementResponse adjust(@Valid @RequestBody AdjustmentRequest request) {
        return stockService.adjust(request);
    }

    @PostMapping("/batches/{batchId}/recall")
    @PreAuthorize("hasAuthority('INVENTORY_RECALL')")
    @Operation(summary = "Recall a batch",
            description = "Zeroes the batch and blocks any further allocation from it.")
    public BatchResponse recall(@PathVariable Long batchId,
                                @Valid @RequestBody RecallBatchRequest request) {
        return stockService.recall(batchId, request.reason());
    }

    @GetMapping("/summary/export")
    @PreAuthorize("hasAuthority('INVENTORY_EXPORT')")
    @Operation(summary = "Export the stock summary to Excel")
    public ResponseEntity<byte[]> exportSummary(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String stockStatus) {

        List<StockSummaryItem> rows = stockService
                .summary(query, categoryId, stockStatus, PageRequest.of(0, 10_000))
                .getContent();

        List<ExcelService.Column<StockSummaryItem>> columns = List.of(
                new ExcelService.Column<>("SKU", StockSummaryItem::sku),
                new ExcelService.Column<>("Brand", StockSummaryItem::brandName),
                new ExcelService.Column<>("Generic", StockSummaryItem::genericName),
                new ExcelService.Column<>("Form", StockSummaryItem::form),
                new ExcelService.Column<>("Strength", StockSummaryItem::strength),
                new ExcelService.Column<>("Schedule", StockSummaryItem::scheduleType),
                new ExcelService.Column<>("MRP", StockSummaryItem::mrp),
                new ExcelService.Column<>("Available", StockSummaryItem::totalAvailable),
                new ExcelService.Column<>("Reserved", StockSummaryItem::totalReserved),
                new ExcelService.Column<>("Sellable", StockSummaryItem::totalSellable),
                new ExcelService.Column<>("Stock value (cost)", StockSummaryItem::stockValueAtCost),
                new ExcelService.Column<>("Batches", StockSummaryItem::batchCount),
                new ExcelService.Column<>("Earliest expiry", StockSummaryItem::earliestExpiry),
                new ExcelService.Column<>("Expiring 30d", StockSummaryItem::qtyExpiring30d),
                new ExcelService.Column<>("Expiring 60d", StockSummaryItem::qtyExpiring60d),
                new ExcelService.Column<>("Expiring 90d", StockSummaryItem::qtyExpiring90d),
                new ExcelService.Column<>("Expired", StockSummaryItem::qtyExpired),
                new ExcelService.Column<>("Status", StockSummaryItem::stockStatus));

        byte[] content = excelService.write("Stock summary", columns, rows);
        auditService.record("Inventory", null, AuditLog.Action.EXPORT,
                "Exported stock summary (" + rows.size() + " medicines)");

        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("stock-summary-" + LocalDate.now() + ".xlsx").build().toString())
                .body(content);
    }
}
