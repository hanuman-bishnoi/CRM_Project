package com.agency.crm.order.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.util.MoneyUtil;
import com.agency.crm.inventory.service.StockService;
import com.agency.crm.order.dto.OrderDtos.RefundRequest;
import com.agency.crm.order.dto.OrderDtos.RefundResponse;
import com.agency.crm.order.dto.OrderDtos.ReturnLine;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.entity.OrderItem;
import com.agency.crm.order.entity.Refund;
import com.agency.crm.order.repository.OrderItemRepository;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.order.repository.RefundRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Refunds, credit notes and returns (blueprint module 14).
 *
 * <p>A refund never exceeds what was actually paid minus what was already
 * refunded, and restocking only puts goods back when the batch has not expired.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class RefundService {

    private final RefundRepository refundRepository;
    private final OrderRepository orderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderService orderService;
    private final StockService stockService;
    private final UserRepository userRepository;
    private final DocumentNumberService documentNumberService;
    private final AuditService auditService;

    @Transactional
    public RefundResponse request(Long orderId, RefundRequest request) {
        Order order = orderService.requireOrder(orderId);

        BigDecimal alreadyRefunded = refundRepository.totalForOrder(orderId,
                List.of(Refund.Status.APPROVED, Refund.Status.PROCESSED));
        BigDecimal refundable = order.getPaidAmount().subtract(alreadyRefunded);

        if (request.amount().compareTo(refundable) > 0) {
            throw new BusinessRuleException("REFUND_TOO_HIGH",
                    "At most INR %s can be refunded on this order"
                            .formatted(MoneyUtil.formatIndian(refundable)));
        }

        Refund refund = new Refund();
        refund.setRefundNo(documentNumberService.next("REF", "REF"));
        refund.setOrderId(orderId);
        refund.setPaymentId(request.paymentId());
        refund.setRefundType(parseType(request.refundType()));
        refund.setAmount(MoneyUtil.scale(request.amount()));
        refund.setReason(request.reason());
        refund.setReasonCode(parseReasonCode(request.reasonCode()));
        refund.setMode(parseMode(request.mode()));
        refund.setRestock(request.restock());
        refund.setRequestedBy(SecurityUtils.currentUserId());
        refund.setStatus(Refund.Status.PENDING);

        if (refund.getRefundType() == Refund.RefundType.CREDIT_NOTE) {
            refund.setCreditNoteNo(documentNumberService.next("CN", "CN"));
        }

        Refund saved = refundRepository.save(refund);

        if (request.returnLines() != null && !request.returnLines().isEmpty()) {
            recordReturnedQuantities(order, request.returnLines());
        }

        auditService.record("Refund", saved.getId(), AuditLog.Action.CREATE,
                "Refund %s requested for order %s: INR %s (%s)".formatted(saved.getRefundNo(),
                        order.getOrderNo(), MoneyUtil.formatIndian(saved.getAmount()),
                        saved.getReasonCode()));
        return toResponse(saved, order);
    }

    @Transactional
    public RefundResponse approve(Long refundId) {
        Refund refund = requireRefund(refundId);
        if (refund.getStatus() != Refund.Status.PENDING) {
            throw new BusinessRuleException("REFUND_NOT_PENDING",
                    "This refund is already " + refund.getStatus());
        }
        refund.setStatus(Refund.Status.APPROVED);
        refund.setApprovedBy(SecurityUtils.currentUserId());
        refund.setApprovedAt(Instant.now());
        Refund saved = refundRepository.save(refund);

        auditService.record("Refund", refundId, AuditLog.Action.APPROVE,
                "Approved refund " + refund.getRefundNo());
        return toResponse(saved, orderService.requireOrder(refund.getOrderId()));
    }

    @Transactional
    public RefundResponse reject(Long refundId, String reason) {
        Refund refund = requireRefund(refundId);
        if (refund.getStatus() != Refund.Status.PENDING) {
            throw new BusinessRuleException("REFUND_NOT_PENDING",
                    "This refund is already " + refund.getStatus());
        }
        refund.setStatus(Refund.Status.REJECTED);
        refund.setReason(refund.getReason() + " | Rejected: " + reason);
        Refund saved = refundRepository.save(refund);
        auditService.record("Refund", refundId, AuditLog.Action.REJECT, reason);
        return toResponse(saved, orderService.requireOrder(refund.getOrderId()));
    }

    /** Marks the money as actually paid back and restocks goods if asked. */
    @Transactional
    public RefundResponse process(Long refundId, String referenceNo) {
        Refund refund = requireRefund(refundId);
        if (refund.getStatus() != Refund.Status.APPROVED) {
            throw new BusinessRuleException("REFUND_NOT_APPROVED",
                    "Approve the refund before processing it");
        }

        Order order = orderService.requireOrder(refund.getOrderId());

        refund.setStatus(Refund.Status.PROCESSED);
        refund.setProcessedAt(Instant.now());
        refund.setReferenceNo(referenceNo);
        Refund saved = refundRepository.save(refund);

        if (refund.isRestock()) {
            restockReturnedItems(order, refund);
        }

        BigDecimal totalRefunded = refundRepository.totalForOrder(order.getId(),
                List.of(Refund.Status.PROCESSED));
        if (totalRefunded.compareTo(order.getPaidAmount()) >= 0) {
            order.setPaymentStatus(Order.PaymentStatus.REFUNDED);
            orderRepository.save(order);
        }

        auditService.record("Refund", refundId, AuditLog.Action.UPDATE,
                "Processed refund %s via %s".formatted(refund.getRefundNo(), refund.getMode()));
        return toResponse(saved, order);
    }

    private void recordReturnedQuantities(Order order, List<ReturnLine> lines) {
        for (ReturnLine line : lines) {
            OrderItem item = orderItemRepository.findByIdAndDeletedAtIsNull(line.orderItemId())
                    .orElseThrow(() -> new NotFoundException("Order item", line.orderItemId()));
            if (!item.getOrderId().equals(order.getId())) {
                throw new BusinessRuleException("ITEM_NOT_IN_ORDER",
                        "Order item " + line.orderItemId() + " is not part of this order");
            }
            int alreadyReturned = item.getReturnedQuantity();
            if (alreadyReturned + line.quantity() > item.getQuantity()) {
                throw new BusinessRuleException("RETURN_TOO_HIGH",
                        "%s: only %d unit(s) can still be returned".formatted(
                                item.getMedicineName(), item.getQuantity() - alreadyReturned));
            }
            item.setReturnedQuantity(alreadyReturned + line.quantity());
            orderItemRepository.save(item);
        }
    }

    private void restockReturnedItems(Order order, Refund refund) {
        for (OrderItem item : orderService.items(order.getId())) {
            if (item.getReturnedQuantity() <= 0 || item.getBatchId() == null) {
                continue;
            }
            try {
                stockService.returnToStock(item.getBatchId(), item.getReturnedQuantity(),
                        "REFUND", refund.getId(),
                        "Returned with refund " + refund.getRefundNo());
            } catch (BusinessRuleException ex) {
                // An expired batch cannot be restocked: log it and carry on.
                log.warn("Could not restock {} from order {}: {}", item.getMedicineName(),
                        order.getOrderNo(), ex.getMessage());
            }
        }
    }

    // ------------------------------------------------------------- queries

    public List<RefundResponse> forOrder(Long orderId) {
        Order order = orderService.requireOrder(orderId);
        return refundRepository.findByOrderIdAndDeletedAtIsNullOrderByCreatedAtDesc(orderId).stream()
                .map(refund -> toResponse(refund, order))
                .toList();
    }

    public Page<RefundResponse> pending(Pageable pageable) {
        return refundRepository.findByStatusAndDeletedAtIsNullOrderByCreatedAtAsc(
                        Refund.Status.PENDING, pageable)
                .map(refund -> toResponse(refund,
                        orderRepository.findByIdAndDeletedAtIsNull(refund.getOrderId()).orElse(null)));
    }

    public Page<RefundResponse> all(Pageable pageable) {
        return refundRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable)
                .map(refund -> toResponse(refund,
                        orderRepository.findByIdAndDeletedAtIsNull(refund.getOrderId()).orElse(null)));
    }

    public long pendingCount() {
        return refundRepository.countByStatusAndDeletedAtIsNull(Refund.Status.PENDING);
    }

    public BigDecimal totalProcessedBetween(Instant from, Instant to) {
        return refundRepository.totalProcessed(from, to);
    }

    private Refund requireRefund(Long id) {
        return refundRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Refund", id));
    }

    private RefundResponse toResponse(Refund refund, Order order) {
        return new RefundResponse(refund.getId(), refund.getRefundNo(), refund.getOrderId(),
                order == null ? null : order.getOrderNo(), refund.getRefundType().name(),
                refund.getAmount(), refund.getReason(), refund.getReasonCode().name(),
                refund.getMode().name(), refund.getStatus().name(), refund.getCreditNoteNo(),
                refund.getRequestedBy(), userName(refund.getRequestedBy()), refund.getApprovedAt(),
                refund.getProcessedAt(), refund.isRestock(), refund.getCreatedAt());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Refund.RefundType parseType(String raw) {
        try {
            return Refund.RefundType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_REFUND_TYPE",
                    "Refund type must be FULL, PARTIAL, CREDIT_NOTE or REPLACEMENT");
        }
    }

    private Refund.ReasonCode parseReasonCode(String raw) {
        try {
            return Refund.ReasonCode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            return Refund.ReasonCode.OTHER;
        }
    }

    private Refund.Mode parseMode(String raw) {
        try {
            return Refund.Mode.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_REFUND_MODE",
                    "Mode must be CASH, UPI, BANK_TRANSFER, CREDIT_NOTE or ADJUSTMENT");
        }
    }
}
