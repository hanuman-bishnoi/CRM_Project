package com.agency.crm.delivery.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;

@Entity
@Table(name = "return_pickups")
@Getter
@Setter
public class ReturnPickup extends TenantEntity {

    public enum ReasonCode {
        WRONG_MEDICINE, DAMAGED, EXPIRED, NOT_REQUIRED, QUALITY, DUPLICATE, OTHER
    }

    public enum Status { REQUESTED, SCHEDULED, PICKED_UP, RECEIVED, INSPECTED, CANCELLED }

    public enum Condition { GOOD, DAMAGED, TAMPERED, EXPIRED }

    @Column(name = "pickup_no", nullable = false, length = 40)
    private String pickupNo;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "shipment_id")
    private Long shipmentId;

    @Column(name = "refund_id")
    private Long refundId;

    @Column(name = "agent_id")
    private Long agentId;

    @Column(name = "reason", nullable = false, length = 300)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 30)
    private ReasonCode reasonCode = ReasonCode.OTHER;

    @Column(name = "scheduled_on")
    private LocalDate scheduledOn;

    @Column(name = "picked_up_at")
    private Instant pickedUpAt;

    @Column(name = "received_at_warehouse_at")
    private Instant receivedAtWarehouseAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.REQUESTED;

    @Enumerated(EnumType.STRING)
    @Column(name = "condition_on_receipt", length = 20)
    private Condition conditionOnReceipt;

    @Column(name = "restockable", nullable = false)
    private boolean restockable = false;

    @Column(name = "restocked_at")
    private Instant restockedAt;

    @Column(name = "inspected_by")
    private Long inspectedBy;

    @Column(name = "notes", length = 400)
    private String notes;
}
