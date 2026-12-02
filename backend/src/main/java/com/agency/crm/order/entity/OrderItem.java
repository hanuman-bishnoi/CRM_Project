package com.agency.crm.order.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One order line, pinned to the batch FEFO allocated. Keeping batch_no and
 * expiry on the line means the invoice and any recall query stay accurate even
 * if the batch row changes later.
 */
@Entity
@Table(name = "order_items")
@Getter
@Setter
public class OrderItem extends TenantEntity {

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "batch_id")
    private Long batchId;

    @Column(name = "prescription_item_id")
    private Long prescriptionItemId;

    @Column(name = "medicine_name", nullable = false, length = 200)
    private String medicineName;

    @Column(name = "batch_no", length = 60)
    private String batchNo;

    @Column(name = "expiry_date")
    private LocalDate expiryDate;

    @Column(name = "hsn_code", length = 10)
    private String hsnCode;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit", nullable = false, length = 20)
    private String unit = "STRIP";

    @Column(name = "mrp", nullable = false, precision = 12, scale = 2)
    private BigDecimal mrp = BigDecimal.ZERO;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice = BigDecimal.ZERO;

    @Column(name = "discount_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal discountPercent = BigDecimal.ZERO;

    @Column(name = "discount_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal discountAmount = BigDecimal.ZERO;

    @Column(name = "taxable_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxableAmount = BigDecimal.ZERO;

    @Column(name = "gst_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstRate = BigDecimal.ZERO;

    @Column(name = "cgst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal cgstAmount = BigDecimal.ZERO;

    @Column(name = "sgst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal sgstAmount = BigDecimal.ZERO;

    @Column(name = "igst_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal igstAmount = BigDecimal.ZERO;

    @Column(name = "line_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineTotal = BigDecimal.ZERO;

    @Column(name = "is_substituted", nullable = false)
    private boolean substituted = false;

    @Column(name = "substituted_for_medicine_id")
    private Long substitutedForMedicineId;

    @Column(name = "returned_quantity", nullable = false)
    private int returnedQuantity = 0;

    public BigDecimal totalTax() {
        return cgstAmount.add(sgstAmount).add(igstAmount);
    }

    public int netQuantity() {
        return Math.max(0, quantity - returnedQuantity);
    }
}
