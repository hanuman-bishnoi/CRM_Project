package com.agency.crm.inventory.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Read-only mapping of the {@code v_stock_summary} database view: medicine-wise
 * totals across every batch and warehouse, stock value, low-stock flag and the
 * 30/60/90 day expiry buckets (blueprint 5.13).
 *
 * <p>A view is not covered by Hibernate's tenant discriminator, so every query
 * against it must filter {@code tenant_id} explicitly.
 */
@Entity
@Immutable
@Subselect("select * from v_stock_summary")
@Table(name = "v_stock_summary")
@Getter
@Setter
public class StockSummaryView {

    @Id
    @Column(name = "medicine_id")
    private Long medicineId;

    @Column(name = "tenant_id")
    private Long tenantId;

    @Column(name = "sku")
    private String sku;

    @Column(name = "brand_name")
    private String brandName;

    @Column(name = "generic_name")
    private String genericName;

    @Column(name = "form")
    private String form;

    @Column(name = "strength")
    private String strength;

    @Column(name = "schedule_type")
    private String scheduleType;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "mrp")
    private BigDecimal mrp;

    @Column(name = "low_stock_threshold")
    private Integer lowStockThreshold;

    @Column(name = "total_available")
    private Integer totalAvailable;

    @Column(name = "total_reserved")
    private Integer totalReserved;

    @Column(name = "total_sellable")
    private Integer totalSellable;

    @Column(name = "stock_value_at_cost")
    private BigDecimal stockValueAtCost;

    @Column(name = "stock_value_at_mrp")
    private BigDecimal stockValueAtMrp;

    @Column(name = "batch_count")
    private Integer batchCount;

    @Column(name = "earliest_expiry")
    private LocalDate earliestExpiry;

    @Column(name = "qty_expiring_30d")
    private Integer qtyExpiring30d;

    @Column(name = "qty_expiring_60d")
    private Integer qtyExpiring60d;

    @Column(name = "qty_expiring_90d")
    private Integer qtyExpiring90d;

    @Column(name = "qty_expired")
    private Integer qtyExpired;

    /** OK, LOW or OUT_OF_STOCK. */
    @Column(name = "stock_status")
    private String stockStatus;
}
