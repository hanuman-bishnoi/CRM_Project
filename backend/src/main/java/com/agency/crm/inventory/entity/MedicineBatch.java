package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Batch-wise stock. FEFO allocation picks the earliest expiry first, and an
 * expired or recalled batch is never allocated (blueprint 5.13).
 */
@Entity
@Table(name = "medicine_batches")
@Getter
@Setter
public class MedicineBatch extends TenantEntity {

    public enum Status { ACTIVE, EXPIRED, RECALLED, QUARANTINED, CONSUMED }

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "batch_no", nullable = false, length = 60)
    private String batchNo;

    @Column(name = "mfg_date")
    private LocalDate mfgDate;

    @Column(name = "expiry_date", nullable = false)
    private LocalDate expiryDate;

    @Column(name = "purchase_rate", nullable = false, precision = 12, scale = 2)
    private BigDecimal purchaseRate = BigDecimal.ZERO;

    @Column(name = "mrp", nullable = false, precision = 12, scale = 2)
    private BigDecimal mrp = BigDecimal.ZERO;

    @Column(name = "sale_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal salePrice = BigDecimal.ZERO;

    @Column(name = "gst_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstRate = BigDecimal.valueOf(12);

    @Column(name = "qty_received", nullable = false)
    private int qtyReceived = 0;

    @Column(name = "qty_available", nullable = false)
    private int qtyAvailable = 0;

    /** Reserved by confirmed orders that have not been dispatched yet. */
    @Column(name = "qty_reserved", nullable = false)
    private int qtyReserved = 0;

    @Column(name = "qty_damaged", nullable = false)
    private int qtyDamaged = 0;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "goods_receipt_id")
    private Long goodsReceiptId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    @Column(name = "recall_reason", length = 300)
    private String recallReason;

    @Column(name = "recalled_at")
    private Instant recalledAt;

    public boolean isExpired() {
        return expiryDate.isBefore(LocalDate.now()) || expiryDate.isEqual(LocalDate.now());
    }

    /** Only an ACTIVE, unexpired batch may be allocated to an order. */
    public boolean isAllocatable() {
        return status == Status.ACTIVE && !isExpired() && sellableQuantity() > 0;
    }

    public int sellableQuantity() {
        return Math.max(0, qtyAvailable - qtyReserved);
    }

    public long daysToExpiry() {
        return java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), expiryDate);
    }
}
