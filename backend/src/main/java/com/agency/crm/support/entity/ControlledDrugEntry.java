package com.agency.crm.support.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/**
 * One line of the statutory Schedule H1 / controlled drug register.
 * Append only: there is no update or delete path, and a database trigger enforces it.
 */
@Entity
@Table(name = "controlled_drug_register")
@Getter
@Setter
public class ControlledDrugEntry extends TenantEntity {

    public enum RegisterType { SCHEDULE_H, SCHEDULE_H1, SCHEDULE_X, NARCOTIC }

    @Column(name = "entry_no", nullable = false)
    private long entryNo;

    @Enumerated(EnumType.STRING)
    @Column(name = "register_type", nullable = false, length = 20)
    private RegisterType registerType = RegisterType.SCHEDULE_H1;

    @Column(name = "entry_date", nullable = false)
    private LocalDate entryDate = LocalDate.now();

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "batch_id")
    private Long batchId;

    @Column(name = "batch_no", length = 60)
    private String batchNo;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "balance_quantity")
    private Integer balanceQuantity;

    @Column(name = "order_id")
    private Long orderId;

    @Column(name = "invoice_id")
    private Long invoiceId;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "patient_name", nullable = false, length = 150)
    private String patientName;

    @Column(name = "patient_address", length = 400)
    private String patientAddress;

    @Column(name = "patient_phone", length = 20)
    private String patientPhone;

    @Column(name = "prescription_id")
    private Long prescriptionId;

    @Column(name = "doctor_name", nullable = false, length = 150)
    private String doctorName;

    @Column(name = "doctor_reg_no", nullable = false, length = 60)
    private String doctorRegNo;

    @Column(name = "prescription_date")
    private LocalDate prescriptionDate;

    @Column(name = "dispensed_by", nullable = false)
    private Long dispensedBy;

    @Column(name = "pharmacist_reg_no", length = 60)
    private String pharmacistRegNo;

    @Column(name = "remarks", length = 400)
    private String remarks;
}
