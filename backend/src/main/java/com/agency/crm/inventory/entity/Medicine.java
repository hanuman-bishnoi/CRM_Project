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

/** Medicine master (blueprint module 13). */
@Entity
@Table(name = "medicines")
@Getter
@Setter
public class Medicine extends TenantEntity {

    public enum Form {
        TABLET, CAPSULE, SYRUP, INJECTION, OINTMENT, CREAM, GEL, DROPS,
        INHALER, POWDER, SACHET, SUSPENSION, SPRAY, PATCH, SUPPOSITORY, OTHER
    }

    /**
     * Schedule H, H1, X and narcotics need a verified prescription before an
     * order can move forward (blueprint 7.8).
     */
    public enum ScheduleType {
        OTC, SCHEDULE_H, SCHEDULE_H1, SCHEDULE_X, SCHEDULE_G, NARCOTIC, AYURVEDIC, DEVICE
    }

    @Column(name = "sku", nullable = false, length = 60)
    private String sku;

    @Column(name = "brand_name", nullable = false, length = 200)
    private String brandName;

    @Column(name = "generic_name", length = 200)
    private String genericName;

    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "manufacturer_id")
    private Long manufacturerId;

    @Column(name = "composition", length = 400)
    private String composition;

    @Column(name = "strength", length = 60)
    private String strength;

    @Enumerated(EnumType.STRING)
    @Column(name = "form", nullable = false, length = 40)
    private Form form = Form.TABLET;

    @Column(name = "pack_size", length = 60)
    private String packSize;

    @Column(name = "units_per_pack", nullable = false)
    private int unitsPerPack = 1;

    @Column(name = "mrp", nullable = false, precision = 12, scale = 2)
    private BigDecimal mrp = BigDecimal.ZERO;

    @Column(name = "sale_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal salePrice = BigDecimal.ZERO;

    @Column(name = "gst_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal gstRate = BigDecimal.valueOf(12);

    @Column(name = "hsn_code", length = 10)
    private String hsnCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "schedule_type", nullable = false, length = 20)
    private ScheduleType scheduleType = ScheduleType.OTC;

    @Column(name = "is_prescription_required", nullable = false)
    private boolean prescriptionRequired = false;

    @Column(name = "is_cold_chain", nullable = false)
    private boolean coldChain = false;

    @Column(name = "is_habit_forming", nullable = false)
    private boolean habitForming = false;

    @Column(name = "storage_instructions", length = 300)
    private String storageInstructions;

    @Column(name = "side_effects", columnDefinition = "text")
    private String sideEffects;

    @Column(name = "contraindications", columnDefinition = "text")
    private String contraindications;

    @Column(name = "low_stock_threshold", nullable = false)
    private int lowStockThreshold = 10;

    @Column(name = "reorder_quantity", nullable = false)
    private int reorderQuantity = 0;

    @Column(name = "image_file_id")
    private Long imageFileId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    /** True when this medicine cannot be dispensed without an approved prescription. */
    public boolean requiresPrescription() {
        return prescriptionRequired
                || scheduleType == ScheduleType.SCHEDULE_H
                || scheduleType == ScheduleType.SCHEDULE_H1
                || scheduleType == ScheduleType.SCHEDULE_X
                || scheduleType == ScheduleType.NARCOTIC;
    }

    /** Schedule H1 and above must also be written into the controlled drug register. */
    public boolean needsRegisterEntry() {
        return scheduleType == ScheduleType.SCHEDULE_H1
                || scheduleType == ScheduleType.SCHEDULE_X
                || scheduleType == ScheduleType.NARCOTIC;
    }
}
