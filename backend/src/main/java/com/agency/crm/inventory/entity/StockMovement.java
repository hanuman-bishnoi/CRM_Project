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

/** Append-only ledger of every stock change, with before and after quantities. */
@Entity
@Table(name = "stock_movements")
@Getter
@Setter
public class StockMovement extends TenantEntity {

    public enum MovementType {
        PURCHASE_IN, SALE_OUT, RESERVE, RELEASE_RESERVE, RETURN_IN,
        TRANSFER_IN, TRANSFER_OUT, ADJUSTMENT_IN, ADJUSTMENT_OUT,
        DAMAGE, EXPIRY_WRITE_OFF, RECALL_WRITE_OFF, OPENING_STOCK
    }

    public enum Direction { IN, OUT }

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "batch_id")
    private Long batchId;

    @Column(name = "warehouse_id", nullable = false)
    private Long warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 30)
    private MovementType movementType;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 3)
    private Direction direction;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "qty_before", nullable = false)
    private int qtyBefore = 0;

    @Column(name = "qty_after", nullable = false)
    private int qtyAfter = 0;

    @Column(name = "rate", precision = 12, scale = 2)
    private BigDecimal rate;

    @Column(name = "value", precision = 14, scale = 2)
    private BigDecimal value;

    @Column(name = "ref_type", length = 30)
    private String refType;

    @Column(name = "ref_id")
    private Long refId;

    @Column(name = "reason", length = 300)
    private String reason;

    @Column(name = "performed_by")
    private Long performedBy;

    @Column(name = "moved_at", nullable = false)
    private Instant movedAt = Instant.now();

    public static StockMovement of(Long medicineId, Long batchId, Long warehouseId,
                                   MovementType type, Direction direction, int quantity,
                                   int before, int after) {
        StockMovement movement = new StockMovement();
        movement.setMedicineId(medicineId);
        movement.setBatchId(batchId);
        movement.setWarehouseId(warehouseId);
        movement.setMovementType(type);
        movement.setDirection(direction);
        movement.setQuantity(quantity);
        movement.setQtyBefore(before);
        movement.setQtyAfter(after);
        return movement;
    }
}
