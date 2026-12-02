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
        Order order = lockOrder(orderId);
        checkRefundable(order, request.amount());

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
        List<ReturnLine> lines = request.returnLines() == null ? List.of() : request.returnLines();
        if (refund.isRestock() && lines.isEmpty()) {
            throw new BusinessRuleException("REFUND_RETURN_LINES_REQUIRED", "Select the returned items to put back in stock");
        }
        refund.setReturnLines(lines.stream().map(line -> new Refund.ReturnedLine(line.orderItemId(), line.quantity())).toList());
        refund.setRequestedBy(SecurityUtils.currentUserId());
        refund.setStatus(Refund.Status.PENDING);

        if (refund.getRefundType() == Refund.RefundType.CREDIT_NOTE) {
            refund.setCreditNoteNo(documentNumberService.next("CN", "CN"));
        }

        Refund saved = refundRepository.save(refund);

        recordReturnedQuantities(order, lines);

        auditService.record("Refund", saved.getId(), AuditLog.Action.CREATE,
                "Refund %s requested for order %s: INR %s (%s)".formatted(saved.getRefundNo(),
                        order.getOrderNo(), MoneyUtil.formatIndian(saved.getAmount()),
                        saved.getReasonCode()));
        return toResponse(saved, order);
    }

    @Transactional
    public RefundResponse approve(Long refundId) {
        Refund refund = lockRefund(refundId);
        Order order = lockOrder(refund.getOrderId());
        if (refund.getStatus() != Refund.Status.PENDING) {
            throw new BusinessRuleException("REFUND_NOT_PENDING",
                    "This refund is already " + refund.getStatus());
        }
        checkRefundable(order, refund.getAmount());
        refund.setStatus(Refund.Status.APPROVED);
        refund.setApprovedBy(SecurityUtils.currentUserId());
        refund.setApprovedAt(Instant.now());
        Refund saved = refundRepository.save(refund);

        auditService.record("Refund", refundId, AuditLog.Action.APPROVE,
                "Approved refund " + refund.getRefundNo());
        return toResponse(saved, order);
    }

    @Transactional
    public RefundResponse reject(Long refundId, String reason) {
        Refund refund = lockRefund(refundId);
        Order order = lockOrder(refund.getOrderId());
        if (refund.getStatus() != Refund.Status.PENDING) {
            throw new BusinessRuleException("REFUND_NOT_PENDING",
                    "This refund is already " + refund.getStatus());
        }
        refund.setStatus(Refund.Status.REJECTED);
        if (refund.getReturnLines() != null) {
            for (Refund.ReturnedLine line : refund.getReturnLines()) {
                orderItemRepository.findByIdAndDeletedAtIsNull(line.orderItemId()).ifPresent(item -> {
                    item.setReturnedQuantity(Math.max(0, item.getReturnedQuantity() - line.quantity()));
                });
            }
        }
        refund.setReason(refund.getReason() + " | Rejected: " + reason);
        Refund saved = refundRepository.save(refund);
        auditService.record("Refund", refundId, AuditLog.Action.REJECT, reason);
        return toResponse(saved, order);
    }

    /** Marks the money as actually paid back and restocks goods if asked. */
    @Transactional
    public RefundResponse process(Long refundId, String referenceNo) {
        Refund refund = lockRefund(refundId);
        if (refund.getStatus() != Refund.Status.APPROVED) {
            throw new BusinessRuleException("REFUND_NOT_APPROVED",
                    "Approve the refund before processing it");
        }

        Order order = lockOrder(refund.getOrderId());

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
        if (refund.getReturnLines() == null) {
            refund.setRestock(false);
            auditService.record("Refund", refund.getId(), AuditLog.Action.UPDATE,
                    "Skipped automatic stock return for a legacy refund without item quantities");
            return;
        }
        for (Refund.ReturnedLine line : refund.getReturnLines()) {
            OrderItem item = orderItemRepository.findByIdAndDeletedAtIsNull(line.orderItemId())
                    .orElseThrow(() -> new NotFoundException("Order item", line.orderItemId()));
            if (!order.getId().equals(item.getOrderId()) || item.getBatchId() == null) {
                continue;
            }
            stockService.returnToStock(item.getBatchId(), line.quantity(), "REFUND", refund.getId(),
                    "Returned with refund " + refund.getRefundNo());
        }
    }

    private void checkRefundable(Order order, BigDecimal amount) {
        BigDecimal committed = refundRepository.totalForOrder(order.getId(), List.of(Refund.Status.APPROVED, Refund.Status.PROCESSED));
        BigDecimal refundable = order.getPaidAmount().subtract(committed);
        if (amount.compareTo(refundable) > 0) {
            throw new BusinessRuleException("REFUND_TOO_HIGH",
                    "At most INR %s can be refunded on this order".formatted(MoneyUtil.formatIndian(refundable)));
        }
    }

    private Order lockOrder(Long id) {
        return orderRepository.findByIdForRefund(id).orElseThrow(() -> new NotFoundException("Order", id));
    }

    private Refund lockRefund(Long id) {
        return refundRepository.findByIdForUpdate(id).orElseThrow(() -> new NotFoundException("Refund", id));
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
