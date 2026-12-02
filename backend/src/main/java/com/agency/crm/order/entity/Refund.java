package com.agency.crm.order.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Entity
@Table(name = "refunds")
@Getter
@Setter
public class Refund extends TenantEntity {

    public enum RefundType { FULL, PARTIAL, CREDIT_NOTE, REPLACEMENT }

    public enum ReasonCode {
        WRONG_MEDICINE, DAMAGED, EXPIRED, DELAY, CANCELLED, QUALITY, DUPLICATE, OTHER
    }

    public enum Mode { CASH, UPI, BANK_TRANSFER, CREDIT_NOTE, ADJUSTMENT }

    public enum Status { PENDING, APPROVED, PROCESSED, REJECTED, CANCELLED }

    @Column(name = "refund_no", nullable = false, length = 40)
    private String refundNo;

    @Column(name = "order_id", nullable = false)
    private Long orderId;

    @Column(name = "payment_id")
    private Long paymentId;

    @Enumerated(EnumType.STRING)
    @Column(name = "refund_type", nullable = false, length = 20)
    private RefundType refundType = RefundType.FULL;

    @Column(name = "amount", nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "reason", nullable = false, length = 400)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "reason_code", nullable = false, length = 30)
    private ReasonCode reasonCode = ReasonCode.OTHER;

    @Enumerated(EnumType.STRING)
    @Column(name = "mode", nullable = false, length = 20)
    private Mode mode = Mode.CASH;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "credit_note_no", length = 40)
    private String creditNoteNo;

    @Column(name = "requested_by")
    private Long requestedBy;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "processed_at")
    private Instant processedAt;

    @Column(name = "reference_no", length = 80)
    private String referenceNo;

    /** True when the returned goods were put back into sellable stock. */
    @Column(name = "restock", nullable = false)
    private boolean restock = false;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "return_lines", columnDefinition = "jsonb")
    private List<ReturnedLine> returnLines;

    public record ReturnedLine(Long orderItemId, int quantity) {}
}
