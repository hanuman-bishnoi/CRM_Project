package com.agency.crm.refill.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** One medicine a patient takes on a regular cycle (blueprint module 16). */
@Entity
@Table(name = "refill_schedules")
@Getter
@Setter
public class RefillSchedule extends TenantEntity {

    public enum Status { ACTIVE, PAUSED, STOPPED, COMPLETED }

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "medicine_id", nullable = false)
    private Long medicineId;

    @Column(name = "prescription_id")
    private Long prescriptionId;

    @Column(name = "last_order_id")
    private Long lastOrderId;

    @Column(name = "cycle_days", nullable = false)
    private int cycleDays = 30;

    @Column(name = "quantity_per_cycle", nullable = false)
    private int quantityPerCycle = 1;

    @Column(name = "last_dispensed_on")
    private LocalDate lastDispensedOn;

    @Column(name = "next_refill_date", nullable = false)
    private LocalDate nextRefillDate;

    @Column(name = "reminder_lead_days", nullable = false)
    private int reminderLeadDays = 3;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    @Column(name = "stop_reason", length = 300)
    private String stopReason;

    @Column(name = "total_cycles_done", nullable = false)
    private int totalCyclesDone = 0;

    @Column(name = "missed_cycles", nullable = false)
    private int missedCycles = 0;

    @Column(name = "last_task_created_on")
    private LocalDate lastTaskCreatedOn;

    @Column(name = "notes", length = 400)
    private String notes;

    /** The day the agent should start calling. */
    public LocalDate reminderDate() {
        return nextRefillDate.minusDays(reminderLeadDays);
    }
}
