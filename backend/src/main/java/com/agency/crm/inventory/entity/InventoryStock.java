package com.agency.crm.inventory.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Per medicine and warehouse roll-up, recomputed from the batches after every
 * movement. The blueprint's must-pass test is that this total always equals the
 * sum of the batch quantities.
 */
@Entity
@Table(name = "inventory_stock")
@Getter
@Setter
public class InventoryStock extends TenantEntity {

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Column(name = "qty_available", nullable = false)
    private int qtyAvailable = 0;

    @Column(name = "qty_reserved", nullable = false)
    private int qtyReserved = 0;

    @Column(name = "stock_value", nullable = false, precision = 14, scale = 2)
    private BigDecimal stockValue = BigDecimal.ZERO;

    @Column(name = "last_movement_at")
    private Instant lastMovementAt;

    @Column(name = "last_counted_at")
    private Instant lastCountedAt;

    public int sellable() {
        return Math.max(0, qtyAvailable - qtyReserved);
    }
}
