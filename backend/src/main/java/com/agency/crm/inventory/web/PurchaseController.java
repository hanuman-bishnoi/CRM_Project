package com.agency.crm.inventory.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.inventory.dto.InventoryDtos.GrnRequest;
import com.agency.crm.inventory.dto.InventoryDtos.GrnResponse;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderRequest;
import com.agency.crm.inventory.dto.InventoryDtos.PurchaseOrderResponse;
import com.agency.crm.inventory.dto.InventoryDtos.SupplierRequest;
import com.agency.crm.inventory.dto.InventoryDtos.SupplierResponse;
import com.agency.crm.inventory.dto.InventoryDtos.WarehouseRequest;
import com.agency.crm.inventory.dto.InventoryDtos.WarehouseResponse;
import com.agency.crm.inventory.entity.PurchaseOrder;
import com.agency.crm.inventory.service.PurchaseService;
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
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Purchase", description = "Suppliers, warehouses, purchase orders and goods receipts")
public class PurchaseController {

    private final PurchaseService purchaseService;

    // ----------------------------------------------------------- suppliers

    @GetMapping("/suppliers")
    @PreAuthorize("hasAuthority('SUPPLIER_VIEW')")
    public PageResponse<SupplierResponse> suppliers(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(purchaseService.suppliers(pageable));
    }

    @GetMapping("/suppliers/active")
    @PreAuthorize("hasAuthority('SUPPLIER_VIEW')")
    public List<SupplierResponse> activeSuppliers() {
        return purchaseService.activeSuppliers();
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SUPPLIER_CREATE')")
    public SupplierResponse createSupplier(@Valid @RequestBody SupplierRequest request) {
        return purchaseService.createSupplier(request);
    }

    @PutMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('SUPPLIER_EDIT')")
    public SupplierResponse updateSupplier(@PathVariable Long id,
                                           @Valid @RequestBody SupplierRequest request) {
        return purchaseService.updateSupplier(id, request);
    }

    // ---------------------------------------------------------- warehouses

    @GetMapping("/warehouses")
    @PreAuthorize("hasAuthority('INVENTORY_VIEW')")
    public List<WarehouseResponse> warehouses(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return purchaseService.warehouses(activeOnly);
    }

    @PostMapping("/warehouses")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('INVENTORY_CREATE')")
    public WarehouseResponse createWarehouse(@Valid @RequestBody WarehouseRequest request) {
        return purchaseService.createWarehouse(request);
    }

    @PutMapping("/warehouses/{id}")
    @PreAuthorize("hasAuthority('INVENTORY_EDIT')")
    public WarehouseResponse updateWarehouse(@PathVariable Long id,
                                             @Valid @RequestBody WarehouseRequest request) {
        return purchaseService.updateWarehouse(id, request);
    }

    // ----------------------------------------------------- purchase orders

    @GetMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('PURCHASE_ORDER_VIEW')")
    public PageResponse<PurchaseOrderResponse> purchaseOrders(
            @RequestParam(required = false) Long supplierId,
            @RequestParam(required = false) PurchaseOrder.Status status,
            @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(purchaseService.purchaseOrders(supplierId, status, pageable));
    }

    @GetMapping("/purchase-orders/{id}")
    @PreAuthorize("hasAuthority('PURCHASE_ORDER_VIEW')")
    public PurchaseOrderResponse purchaseOrder(@PathVariable Long id) {
        return purchaseService.purchaseOrder(id);
    }

    @PostMapping("/purchase-orders")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PURCHASE_ORDER_CREATE')")
    @Operation(summary = "Create a purchase order",
            description = "Refused when the supplier's drug licence has expired.")
    public PurchaseOrderResponse createPurchaseOrder(@Valid @RequestBody PurchaseOrderRequest request) {
        return purchaseService.createPurchaseOrder(request);
    }

    @PatchMapping("/purchase-orders/{id}/approve")
    @PreAuthorize("hasAuthority('PURCHASE_ORDER_APPROVE')")
    public PurchaseOrderResponse approve(@PathVariable Long id) {
        return purchaseService.approvePurchaseOrder(id);
    }

    @PatchMapping("/purchase-orders/{id}/cancel")
    @PreAuthorize("hasAuthority('PURCHASE_ORDER_EDIT')")
    public PurchaseOrderResponse cancel(@PathVariable Long id, @RequestParam String reason) {
        return purchaseService.cancelPurchaseOrder(id, reason);
    }

    // ------------------------------------------------------ goods receipts

    @GetMapping("/inventory/receipts")
    @PreAuthorize("hasAuthority('GRN_VIEW')")
    public PageResponse<GrnResponse> goodsReceipts(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(purchaseService.goodsReceipts(pageable));
    }

    @GetMapping("/inventory/receipts/{id}")
    @PreAuthorize("hasAuthority('GRN_VIEW')")
    public GrnResponse goodsReceipt(@PathVariable Long id) {
        return purchaseService.goodsReceipt(id);
    }

    @PostMapping("/inventory/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('GRN_POST')")
    @Operation(summary = "Receive goods (GRN)",
            description = "Creates or tops up batches and puts stock in. An expiry date that is "
                    + "not in the future is refused, and a cold-chain medicine cannot be received "
                    + "into a warehouse without cold storage.")
    public GrnResponse receiveGoods(@Valid @RequestBody GrnRequest request) {
        return purchaseService.receiveGoods(request);
    }
}
