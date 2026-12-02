package com.agency.crm.sales.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.sales.dto.SalesDtos.ProductRequest;
import com.agency.crm.sales.dto.SalesDtos.ProductResponse;
import com.agency.crm.sales.dto.SalesDtos.QuotationRequest;
import com.agency.crm.sales.dto.SalesDtos.QuotationResponse;
import com.agency.crm.sales.entity.Quotation;
import com.agency.crm.sales.service.ProductService;
import com.agency.crm.sales.service.QuotationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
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

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Quotations & products", description = "Product catalog and quotations with PDF")
public class QuotationController {

    private final QuotationService quotationService;
    private final ProductService productService;

    @GetMapping("/quotations")
    @PreAuthorize("hasAuthority('QUOTATION_VIEW')")
    public PageResponse<QuotationResponse> list(@RequestParam(required = false) Quotation.Status status,
                                                @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(quotationService.search(status, pageable));
    }

    @GetMapping("/quotations/{id}")
    @PreAuthorize("hasAuthority('QUOTATION_VIEW')")
    public QuotationResponse get(@PathVariable Long id) {
        return quotationService.get(id);
    }

    @PostMapping("/quotations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Create a quotation; totals, tax and discount are computed server-side")
    public QuotationResponse create(@Valid @RequestBody QuotationRequest request) {
        return quotationService.create(request);
    }

    @PutMapping("/quotations/{id}")
    @PreAuthorize("hasAuthority('QUOTATION_EDIT')")
    public QuotationResponse update(@PathVariable Long id, @Valid @RequestBody QuotationRequest request) {
        return quotationService.update(id, request);
    }

    @PatchMapping("/quotations/{id}/send")
    @PreAuthorize("hasAuthority('QUOTATION_EDIT')")
    public QuotationResponse send(@PathVariable Long id) {
        return quotationService.send(id);
    }

    @PatchMapping("/quotations/{id}/accept")
    @PreAuthorize("hasAuthority('QUOTATION_EDIT')")
    public QuotationResponse accept(@PathVariable Long id) {
        return quotationService.decide(id, true, null);
    }

    @PatchMapping("/quotations/{id}/reject")
    @PreAuthorize("hasAuthority('QUOTATION_EDIT')")
    public QuotationResponse reject(@PathVariable Long id, @RequestParam(required = false) String reason) {
        return quotationService.decide(id, false, reason);
    }

    @PostMapping("/quotations/{id}/revise")
    @PreAuthorize("hasAuthority('QUOTATION_CREATE')")
    @Operation(summary = "Copy into a new draft and mark the old one revised")
    public QuotationResponse revise(@PathVariable Long id) {
        return quotationService.revise(id);
    }

    @GetMapping("/quotations/{id}/pdf")
    @PreAuthorize("hasAuthority('QUOTATION_VIEW')")
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename("quotation-" + id + ".pdf").build().toString())
                .body(quotationService.pdf(id));
    }

    @DeleteMapping("/quotations/{id}")
    @PreAuthorize("hasAuthority('QUOTATION_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        quotationService.softDelete(id);
        return ActionResponse.ok("Quotation deleted");
    }

    // -------------------------------------------------------------- products

    @GetMapping("/products")
    @PreAuthorize("hasAuthority('PRODUCT_VIEW')")
    public PageResponse<ProductResponse> products(@RequestParam(required = false) String query,
                                                  @RequestParam(defaultValue = "false") boolean activeOnly,
                                                  @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(productService.search(query, activeOnly, pageable));
    }

    @PostMapping("/products")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PRODUCT_CREATE')")
    public ProductResponse createProduct(@Valid @RequestBody ProductRequest request) {
        return productService.create(request);
    }

    @PutMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_EDIT')")
    public ProductResponse updateProduct(@PathVariable Long id, @Valid @RequestBody ProductRequest request) {
        return productService.update(id, request);
    }

    @DeleteMapping("/products/{id}")
    @PreAuthorize("hasAuthority('PRODUCT_DELETE')")
    public ActionResponse deleteProduct(@PathVariable Long id) {
        productService.delete(id);
        return ActionResponse.ok("Product removed");
    }
}
