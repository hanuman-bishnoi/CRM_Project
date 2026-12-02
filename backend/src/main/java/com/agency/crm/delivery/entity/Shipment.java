package com.agency.crm.delivery.entity;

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
 * A shipment whose status staff update by hand. There is no live tracking in V1:
 * the history of who changed it and when is the record.
 */
@Entity
@Table(name = "shipments")
@Getter
@Setter
public class Shipment extends TenantEntity {

    public enum DeliveryType { STANDARD, EXPRESS, SAME_DAY, PICKUP }

    public enum Status {
        PACKED, DISPATCHED, OUT_FOR_DELIVERY, DELIVERED, FAILED, RETURNED, CANCELLED
    }

    public enum FailureCode {
        CUSTOMER_UNAVAILABLE, WRONG_ADDRESS, REFUSED, PAYMENT_ISSUE,
        AREA_NOT_SERVICEABLE, DAMAGED, OTHER
    }

    @Column(name = "shipment_no", nullable = false, length = 40)
    private String shipmentNo;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "agent_id")
    private Long agentId;

    @Column(name = "courier_name", length = 150)
    private String courierName;

    @Column(name = "tracking_number", length = 80)
    private String trackingNumber;

    @Enumerated(EnumType.STRING)
    @Column(name = "delivery_type", nullable = false, length = 20)
    private DeliveryType deliveryType = DeliveryType.STANDARD;

    @Column(name = "is_cold_chain", nullable = false)
    private boolean coldChain = false;

    @Column(name = "packed_at")
    private Instant packedAt;

    @Column(name = "packed_by")
    private Long packedBy;

    @Column(name = "dispatched_at")
    private Instant dispatchedAt;

    @Column(name = "out_for_delivery_at")
    private Instant outForDeliveryAt;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 25)
    private Status status = Status.PACKED;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount = 0;

    @Column(name = "failure_reason", length = 300)
    private String failureReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "failure_code", length = 30)
    private FailureCode failureCode;

    @Column(name = "next_attempt_date")
    private LocalDate nextAttemptDate;

    @Column(name = "recipient_name", length = 150)
    private String recipientName;

    @Column(name = "recipient_phone", length = 20)
    private String recipientPhone;

    @Column(name = "delivery_address", length = 400)
    private String deliveryAddress;

    @Column(name = "pincode", length = 6)
    private String pincode;

    @Column(name = "cod_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal codAmount = BigDecimal.ZERO;

    @Column(name = "cod_collected", nullable = false, precision = 14, scale = 2)
    private BigDecimal codCollected = BigDecimal.ZERO;

    @Column(name = "delivery_notes", length = 400)
    private String deliveryNotes;

    public boolean isActive() {
        return status == Status.PACKED || status == Status.DISPATCHED
                || status == Status.OUT_FOR_DELIVERY || status == Status.FAILED;
    }
}
