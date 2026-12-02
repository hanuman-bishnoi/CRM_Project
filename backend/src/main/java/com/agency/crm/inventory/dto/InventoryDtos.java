package com.agency.crm.inventory.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class InventoryDtos {

    private InventoryDtos() {
    }

    // ------------------------------------------------------------ medicine

    public record MedicineRequest(
            @NotBlank @Size(max = 60) String sku,
            @NotBlank @Size(max = 200) String brandName,
            @Size(max = 200) String genericName,
            Long categoryId,
            Long manufacturerId,
            @Size(max = 400) String composition,
            @Size(max = 60) String strength,
            @NotBlank String form,
            @Size(max = 60) String packSize,
            @Min(1) int unitsPerPack,
            @PositiveOrZero BigDecimal mrp,
            @PositiveOrZero BigDecimal salePrice,
            @DecimalMin("0.0") BigDecimal gstRate,
            @Size(max = 10) String hsnCode,
            @NotBlank String scheduleType,
            boolean prescriptionRequired,
            boolean coldChain,
            boolean habitForming,
            @Size(max = 300) String storageInstructions,
            String sideEffects,
            String contraindications,
            @PositiveOrZero int lowStockThreshold,
            @PositiveOrZero int reorderQuantity,
            List<Long> saltIds,
            boolean active
    ) {
    }

    public record MedicineResponse(
            Long id, String sku, String brandName, String genericName, Long categoryId,
            String categoryName, Long manufacturerId, String manufacturerName, String composition,
            String strength, String form, String packSize, int unitsPerPack, BigDecimal mrp,
            BigDecimal salePrice, BigDecimal gstRate, String hsnCode, String scheduleType,
            boolean prescriptionRequired, boolean coldChain, boolean habitForming,
            String storageInstructions, int lowStockThreshold, int reorderQuantity,
            List<SaltResponse> salts, int totalAvailable, String stockStatus, boolean active
    ) {
    }

    public record MedicineListItem(
            Long id, String sku, String brandName, String genericName, String strength, String form,
            String scheduleType, BigDecimal mrp, BigDecimal gstRate, boolean prescriptionRequired,
            int totalAvailable, String stockStatus, boolean active
    ) {
    }

    public record SaltResponse(Long id, String name, String therapeuticClass, String strength) {
    }

    public record SaltRequest(
            @NotBlank @Size(max = 180) String name,
            @Size(max = 150) String therapeuticClass,
            String description,
            boolean active
    ) {
    }

    public record CategoryRequest(
            @NotBlank @Size(max = 120) String name,
            Long parentId,
            @Size(max = 300) String description,
            boolean active
    ) {
    }

    public record ManufacturerRequest(
            @NotBlank @Size(max = 180) String name,
            @Size(max = 40) String code,
            @Size(max = 300) String address,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Size(max = 20) String phone,
            @Size(max = 150) String email,
            @Size(max = 60) String licenseNo,
            boolean active
    ) {
    }

    // ------------------------------------------------------------- batches

    public record BatchResponse(
            Long id, Long medicineId, String medicineName, String batchNo, LocalDate mfgDate,
            LocalDate expiryDate, long daysToExpiry, BigDecimal purchaseRate, BigDecimal mrp,
            BigDecimal salePrice, BigDecimal gstRate, int qtyReceived, int qtyAvailable,
            int qtyReserved, int sellable, Long supplierId, String supplierName,
            Long warehouseId, String warehouseName, String status, String expiryBucket
    ) {
    }

    public record RecallBatchRequest(
            @NotBlank @Size(max = 300) String reason
    ) {
    }

    /** Everything affected by a recall, so patients can be contacted. */
    public record RecallImpactResponse(
            Long batchId, String batchNo, String medicineName, int ordersAffected,
            List<AffectedPatient> patients
    ) {
    }

    public record AffectedPatient(Long patientId, String name, String phone, Long orderId,
                                  String orderNo, int quantity) {
    }

    // --------------------------------------------------------- stock view

    public record StockSummaryItem(
            Long medicineId, String sku, String brandName, String genericName, String form,
            String strength, String scheduleType, BigDecimal mrp, int lowStockThreshold,
            int totalAvailable, int totalReserved, int totalSellable,
            BigDecimal stockValueAtCost, BigDecimal stockValueAtMrp, int batchCount,
            LocalDate earliestExpiry, int qtyExpiring30d, int qtyExpiring60d, int qtyExpiring90d,
            int qtyExpired, String stockStatus
    ) {
    }

    public record StockOverview(
            BigDecimal totalStockValue, long medicinesInStock, long lowStockCount,
            long outOfStockCount, long nearExpiryCount, long expiredBatchCount
    ) {
    }

    public record AdjustmentRequest(
            @NotNull Long medicineId,
            Long batchId,
            Long warehouseId,
            @NotNull Integer quantity,
            @NotBlank String movementType,
            @NotBlank @Size(max = 300) String reason
    ) {
    }

    public record MovementResponse(
            Long id, Long medicineId, String medicineName, Long batchId, String batchNo,
            Long warehouseId, String movementType, String direction, int quantity,
            int qtyBefore, int qtyAfter, BigDecimal rate, BigDecimal value,
            String refType, Long refId, String reason, String performedByName, Instant movedAt
    ) {
    }

    // ------------------------------------------------- suppliers and POs

    public record SupplierRequest(
            @NotBlank @Size(max = 40) String code,
            @NotBlank @Size(max = 200) String name,
            @Size(max = 120) String contactPerson,
            @Size(max = 20) String phone,
            @Size(max = 20) String altPhone,
            @Size(max = 150) String email,
            @Size(max = 15) String gstin,
            @Size(max = 10) String pan,
            @Size(max = 60) String drugLicenseNo,
            LocalDate licenseExpiry,
            @Size(max = 300) String address,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Size(max = 2) String stateCode,
            @Size(max = 6) String pincode,
            @Size(max = 100) String paymentTerms,
            @PositiveOrZero int creditDays,
            boolean active
    ) {
    }

    public record SupplierResponse(
            Long id, String code, String name, String contactPerson, String phone, String email,
            String gstin, String drugLicenseNo, LocalDate licenseExpiry, boolean licenceValid,
            String city, String state, int creditDays, boolean active
    ) {
    }

    public record WarehouseRequest(
            @NotBlank @Size(max = 30) String code,
            @NotBlank @Size(max = 150) String name,
            @NotBlank String warehouseType,
            Long branchId,
            @Size(max = 300) String address,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Size(max = 6) String pincode,
            Long inchargeUserId,
            @Size(max = 60) String drugLicenseNo,
            boolean coldChain,
            boolean defaultWarehouse,
            boolean active
    ) {
    }

    public record WarehouseResponse(
            Long id, String code, String name, String warehouseType, Long branchId, String city,
            Long inchargeUserId, String inchargeName, boolean coldChain, boolean defaultWarehouse,
            boolean active
    ) {
    }

    public record PurchaseOrderRequest(
            @NotNull Long supplierId,
            @NotNull Long warehouseId,
            LocalDate poDate,
            LocalDate expectedDate,
            @NotEmpty @Valid List<PurchaseOrderItemRequest> items,
            @PositiveOrZero BigDecimal discountAmount,
            String notes
    ) {
    }

    public record PurchaseOrderItemRequest(
            @NotNull Long medicineId,
            @Positive int quantity,
            @PositiveOrZero int freeQuantity,
            @NotNull @PositiveOrZero BigDecimal purchaseRate,
            @PositiveOrZero BigDecimal mrp,
            @PositiveOrZero BigDecimal discountPercent,
            @PositiveOrZero BigDecimal gstRate
    ) {
    }

    public record PurchaseOrderResponse(
            Long id, String poNo, Long supplierId, String supplierName, Long warehouseId,
            String warehouseName, LocalDate poDate, LocalDate expectedDate, BigDecimal subtotal,
            BigDecimal discountAmount, BigDecimal taxAmount, BigDecimal total, String status,
            String paymentStatus, String notes, List<PurchaseOrderItemResponse> items
    ) {
    }

    public record PurchaseOrderItemResponse(
            Long id, Long medicineId, String medicineName, int quantity, int receivedQuantity,
            int freeQuantity, int pendingQuantity, BigDecimal purchaseRate, BigDecimal mrp,
            BigDecimal discountPercent, BigDecimal gstRate, BigDecimal taxAmount, BigDecimal lineTotal
    ) {
    }

    // ----------------------------------------------------------- receipts

    public record GrnRequest(
            Long purchaseOrderId,
            @NotNull Long supplierId,
            @NotNull Long warehouseId,
            LocalDate receivedOn,
            @Size(max = 60) String supplierInvoiceNo,
            LocalDate supplierInvoiceDate,
            Long supplierInvoiceFileId,
            @NotEmpty @Valid List<GrnItemRequest> items,
            String notes
    ) {
    }

    public record GrnItemRequest(
            @NotNull Long medicineId,
            @NotBlank @Size(max = 60) String batchNo,
            LocalDate mfgDate,
            @NotNull LocalDate expiryDate,
            @Positive int quantity,
            @PositiveOrZero int freeQuantity,
            @NotNull @PositiveOrZero BigDecimal purchaseRate,
            @NotNull @PositiveOrZero BigDecimal mrp,
            @PositiveOrZero BigDecimal salePrice,
            @PositiveOrZero BigDecimal gstRate
    ) {
    }

    public record GrnResponse(
            Long id, String grnNo, Long purchaseOrderId, Long supplierId, String supplierName,
            Long warehouseId, String warehouseName, LocalDate receivedOn, String supplierInvoiceNo,
            int totalItems, int totalQuantity, BigDecimal subtotal, BigDecimal taxAmount,
            BigDecimal total, String status, Instant postedAt, List<BatchResponse> batches
    ) {
    }

    /** One FEFO allocation: which batch, how many units. */
    public record AllocationLine(Long batchId, String batchNo, LocalDate expiryDate, int quantity,
                                 BigDecimal salePrice, BigDecimal mrp, BigDecimal gstRate) {
    }
}
