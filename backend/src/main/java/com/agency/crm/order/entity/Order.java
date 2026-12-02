package com.agency.crm.order.entity;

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
 * A medicine order (blueprint module 14).
 *
 * <p>Status is updated manually by staff, as V1 has no courier or payment
 * integration. Stock is reserved when the order is confirmed, deducted on
 * dispatch and released on cancellation.
 */
@Entity
@Table(name = "orders")
@Getter
@Setter
public class Order extends TenantEntity {

    public enum OrderType { NEW, REFILL, REPEAT, REPLACEMENT }

    public enum Source { TELECALL, WALK_IN, WEBSITE, APP, REFILL_JOB, FIELD_VISIT }

    public enum Status {
        CREATED, RX_PENDING, RX_VERIFIED, PACKED, SHIPPED, DELIVERED, CANCELLED, RETURNED
    }

    public enum PaymentStatus { PENDING, PARTIAL, PAID, COD, REFUNDED, CANCELLED }

    @Column(name = "order_no", nullable = false, length = 40)
    private String orderNo;

    @Column(name = "patient_id", nullable = false)
    private Long patientId;

    @Column(name = "family_member_id")
    private Long familyMemberId;

    @Column(name = "address_id")
    private Long addressId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "prescription_id")
    private Long prescriptionId;

    @Column(name = "warehouse_id")
    private Long warehouseId;

    @Column(name = "branch_id")
    private Long branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "order_type", nullable = false, length = 20)
    private OrderType orderType = OrderType.NEW;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private Source source = Source.TELECALL;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.CREATED;

    @Column(name = "requires_prescription", nullable = false)
    private boolean requiresPrescription = false;

    @Column(name = "subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(name = "discount", nullable = false, precision = 14, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;

    @Column(name = "coupon_id")
    private Long couponId;

    @Column(name = "coupon_discount", nullable = false, precision = 14, scale = 2)
    private BigDecimal couponDiscount = BigDecimal.ZERO;

    @Column(name = "tax", nullable = false, precision = 14, scale = 2)
    private BigDecimal tax = BigDecimal.ZERO;

    @Column(name = "delivery_fee", nullable = false, precision = 12, scale = 2)
    private BigDecimal deliveryFee = BigDecimal.ZERO;

    @Column(name = "round_off", nullable = false, precision = 6, scale = 2)
    private BigDecimal roundOff = BigDecimal.ZERO;

    @Column(name = "total", nullable = false, precision = 14, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(name = "paid_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(name = "due_amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal dueAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_status", nullable = false, length = 20)
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    @Column(name = "is_cold_chain", nullable = false)
    private boolean coldChain = false;

    @Column(name = "expected_delivery_date")
    private LocalDate expectedDeliveryDate;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Column(name = "cancel_reason", length = 300)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancelled_by")
    private Long cancelledBy;

    @Column(name = "delivered_at")
    private Instant deliveredAt;

    /** True once stock has been reserved for this order. */
    @Column(name = "stock_reserved", nullable = false)
    private boolean stockReserved = false;

    /** True once stock has actually left the shelf (dispatch). */
    @Column(name = "stock_deducted", nullable = false)
    private boolean stockDeducted = false;

    @Column(name = "assigned_to")
    private Long assignedTo;

    public boolean isEditable() {
        return status == Status.CREATED || status == Status.RX_PENDING;
    }

    public boolean isCancellable() {
        return status != Status.DELIVERED && status != Status.CANCELLED && status != Status.RETURNED;
    }

    public boolean isDispatched() {
        return status == Status.SHIPPED || status == Status.DELIVERED;
    }
}
