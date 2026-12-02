package com.agency.crm.order.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.order.dto.OrderDtos.GstSummaryResponse;
import com.agency.crm.order.dto.OrderDtos.InvoiceResponse;
import com.agency.crm.order.dto.OrderDtos.RefundResponse;
import com.agency.crm.order.service.InvoiceService;
import com.agency.crm.order.service.RefundService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Invoices", description = "GST invoices, register and GST summary")
public class InvoiceController {

    private final InvoiceService invoiceService;
    private final RefundService refundService;

    @PostMapping("/orders/{orderId}/invoice")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('INVOICE_GENERATE')")
    @Operation(summary = "Generate the GST invoice for an order",
            description = "The number is sequential per financial year with no gaps. A second "
                    + "invoice for the same order is refused until the first is cancelled.")
    public InvoiceResponse generate(@PathVariable Long orderId) {
        return invoiceService.generate(orderId);
    }

    @GetMapping("/orders/{orderId}/invoice")
    @PreAuthorize("hasAuthority('INVOICE_VIEW')")
    public ResponseEntity<InvoiceResponse> forOrder(@PathVariable Long orderId) {
        return invoiceService.forOrder(orderId)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/invoices/{id}")
    @PreAuthorize("hasAuthority('INVOICE_VIEW')")
    public InvoiceResponse get(@PathVariable Long id) {
        return invoiceService.get(id);
    }

    @GetMapping("/invoices/{id}/pdf")
    @PreAuthorize("hasAuthority('INVOICE_VIEW')")
    @Operation(summary = "Invoice PDF for download or print")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        byte[] content = invoiceService.pdf(id);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("invoice-" + id + ".pdf").build().toString())
                .body(content);
    }

    @PatchMapping("/invoices/{id}/cancel")
    @PreAuthorize("hasAuthority('INVOICE_CANCEL')")
    public InvoiceResponse cancel(@PathVariable Long id, @RequestParam String reason) {
        return invoiceService.cancel(id, reason);
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAuthority('INVOICE_VIEW')")
    @Operation(summary = "Sales and invoice register for a date range")
    public PageResponse<InvoiceResponse> register(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(invoiceService.register(from, to, pageable));
    }

    @GetMapping("/invoices/gst-summary")
    @PreAuthorize("hasAuthority('REPORT_VIEW')")
    @Operation(summary = "GST summary with the HSN-wise breakdown")
    public GstSummaryResponse gstSummary(@RequestParam(required = false) LocalDate from,
                                         @RequestParam(required = false) LocalDate to) {
        return invoiceService.gstSummary(from, to);
    }

    // ------------------------------------------------------------- refunds

    @GetMapping("/refunds")
    @PreAuthorize("hasAuthority('REFUND_VIEW')")
    public PageResponse<RefundResponse> refunds(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(refundService.all(pageable));
    }

    @GetMapping("/refunds/pending")
    @PreAuthorize("hasAuthority('REFUND_APPROVE')")
    public PageResponse<RefundResponse> pendingRefunds(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(refundService.pending(pageable));
    }

    @PatchMapping("/refunds/{id}/approve")
    @PreAuthorize("hasAuthority('REFUND_APPROVE')")
    public RefundResponse approveRefund(@PathVariable Long id) {
        return refundService.approve(id);
    }

    @PatchMapping("/refunds/{id}/reject")
    @PreAuthorize("hasAuthority('REFUND_APPROVE')")
    public RefundResponse rejectRefund(@PathVariable Long id, @RequestParam String reason) {
        return refundService.reject(id, reason);
    }

    @PatchMapping("/refunds/{id}/process")
    @PreAuthorize("hasAuthority('REFUND_APPROVE')")
    @Operation(summary = "Mark the money paid back and restock the goods if requested")
    public RefundResponse processRefund(@PathVariable Long id,
                                        @RequestParam(required = false) String referenceNo) {
        return refundService.process(id, referenceNo);
    }
}
