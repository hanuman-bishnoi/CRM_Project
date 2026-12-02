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

/** A manually recorded payment. V1 has no payment gateway. */
@Entity
@Table(name = "order_payments")
@Getter
@Setter
public class OrderPayment extends TenantEntity {

    public enum Mode { CASH, UPI, CARD, COD, BANK_TRANSFER, CHEQUE, WALLET, CREDIT_NOTE }

    public enum Status { RECEIVED, PENDING, BOUNCED, CANCELLED, REFUNDED }

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "payment_no", nullable = false, length = 40)
    private String paymentNo;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 20)
    private Mode mode = Mode.CASH;

    @Column(name = "reference_no", length = 80)
    private String referenceNo;

    @Column(name = "paid_at", nullable = false)
    private Instant paidAt = Instant.now();

    @Column(name = "received_by")
    private Long receivedBy;

    /** Set when a delivery agent collected cash on delivery. */
    @Column(name = "collected_by_agent_id")
    private Long collectedByAgentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.RECEIVED;

    @Column(name = "notes", length = 300)
    private String notes;

    public boolean countsTowardsPaid() {
        return status == Status.RECEIVED;
    }
}
