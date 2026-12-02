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
 * Goods receipt note. Posting a GRN is what creates batches and puts stock in
 * (blueprint module 13).
 */
@Entity
@Table(name = "goods_receipts")
@Getter
@Setter
public class GoodsReceipt extends TenantEntity {

    public enum Status { DRAFT, POSTED, CANCELLED }

    @Column(name = "grn_no", nullable = false, length = 40)
    private String grnNo;

    @Column(name = "purchase_order_id")
    private Long purchaseOrderId;

    @Column(name = "supplier_id", nullable = false)
    private Long supplierId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "received_on", nullable = false)
    private LocalDate receivedOn = LocalDate.now();

    @Column(name = "supplier_invoice_no", length = 60)
    private String supplierInvoiceNo;

    @Column(name = "supplier_invoice_date")
    private LocalDate supplierInvoiceDate;

    @Column(name = "supplier_invoice_file_id")
    private Long supplierInvoiceFileId;

    @Column(name = "total_items", nullable = false)
    private int totalItems = 0;

    @Column(name = "total_quantity", nullable = false)
    private int totalQuantity = 0;

    @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "tax_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(name = "total", nullable = false, precision = 14, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Column(name = "received_by")
    private Long receivedBy;

    @Column(name = "verified_by")
    private Long verifiedBy;

    @Column(name = "posted_at")
    private Instant postedAt;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    public boolean isPosted() {
        return status == Status.POSTED;
    }
}
