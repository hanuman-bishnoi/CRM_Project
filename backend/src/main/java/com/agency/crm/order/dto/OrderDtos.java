package com.agency.crm.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class OrderDtos {

    private OrderDtos() {
    }

    public record CreateOrderRequest(
            @NotNull Long patientId,
            Long familyMemberId,
            Long addressId,
            Long leadId,
            Long prescriptionId,
            Long warehouseId,
            String orderType,
            String source,
            @NotEmpty @Valid List<OrderItemRequest> items,
            @PositiveOrZero BigDecimal discount,
            @Size(max = 40) String couponCode,
            @PositiveOrZero BigDecimal deliveryFee,
            LocalDate expectedDeliveryDate,
            String notes,
            /** true reserves stock immediately; false leaves the order as a draft. */
            boolean confirmNow
    ) {
    }

    public record OrderItemRequest(
            @NotNull Long medicineId,
            @Positive int quantity,
            BigDecimal unitPrice,
            @PositiveOrZero BigDecimal discountPercent,
            Long prescriptionItemId,
            Long substitutedForMedicineId
    ) {
    }

    public record OrderResponse(
            Long id, String orderNo, Long patientId, String patientName, String patientPhone,
            Long familyMemberId, Long addressId, String deliveryAddress, Long leadId,
            Long prescriptionId, String prescriptionNo, Long warehouseId, String orderType,
            String source, String status, boolean requiresPrescription, BigDecimal subtotal,
            BigDecimal discount, Long couponId, BigDecimal couponDiscount, BigDecimal tax,
            BigDecimal deliveryFee, BigDecimal roundOff, BigDecimal total, BigDecimal paidAmount,
            BigDecimal dueAmount, String paymentStatus, boolean coldChain,
            LocalDate expectedDeliveryDate, String notes, boolean stockReserved,
            boolean stockDeducted, Long invoiceId, String invoiceNo, List<OrderItemResponse> items,
            Instant createdAt, Long createdBy, String createdByName
    ) {
    }

    public record OrderItemResponse(
            Long id, Long medicineId, String medicineName, Long batchId, String batchNo,
            LocalDate expiryDate, String hsnCode, int quantity, String unit, BigDecimal mrp,
            BigDecimal unitPrice, BigDecimal discountPercent, BigDecimal discountAmount,
            BigDecimal taxableAmount, BigDecimal gstRate, BigDecimal cgstAmount,
            BigDecimal sgstAmount, BigDecimal igstAmount, BigDecimal lineTotal,
            boolean substituted, int returnedQuantity
    ) {
    }

    public record OrderListItem(
            Long id, String orderNo, Long patientId, String patientName, String patientPhone,
            String status, String paymentStatus, BigDecimal total, BigDecimal dueAmount,
            boolean coldChain, boolean requiresPrescription, LocalDate expectedDeliveryDate,
            Instant createdAt, String createdByName
    ) {
    }

    public record UpdateStatusRequest(
            @NotBlank String status,
            @Size(max = 400) String note
    ) {
    }

    public record CancelOrderRequest(
            @NotBlank @Size(max = 300) String reason,
            boolean refundPaidAmount
    ) {
    }

    public record PaymentRequest(
            @NotNull @Positive BigDecimal amount,
            @NotBlank String mode,
            @Size(max = 80) String referenceNo,
            Instant paidAt,
            Long collectedByAgentId,
            @Size(max = 300) String notes
    ) {
    }

    public record PaymentResponse(
            Long id, Long orderId, String paymentNo, BigDecimal amount, String mode,
            String referenceNo, Instant paidAt, Long receivedBy, String receivedByName,
            String status, String notes
    ) {
    }

    public record InvoiceResponse(
            Long id, String invoiceNo, String financialYear, long sequenceNo, Long orderId,
            String orderNo, Long patientId, LocalDate invoiceDate, String sellerName,
            String sellerGstin, String sellerAddress, String sellerDrugLicense, String buyerName,
            String buyerGstin, String buyerAddress, String placeOfSupply, boolean interstate,
            BigDecimal taxableValue, BigDecimal cgstTotal, BigDecimal sgstTotal,
            BigDecimal igstTotal, BigDecimal discountTotal, BigDecimal deliveryFee,
            BigDecimal roundOff, BigDecimal grandTotal, String amountInWords, String status,
            Long pdfFileId, List<InvoiceItemResponse> items
    ) {
    }

    public record InvoiceItemResponse(
            int srNo, String description, String hsnCode, String batchNo, LocalDate expiryDate,
            int quantity, String unit, BigDecimal mrp, BigDecimal rate, BigDecimal discountAmount,
            BigDecimal taxableValue, BigDecimal gstRate, BigDecimal cgstAmount,
            BigDecimal sgstAmount, BigDecimal igstAmount, BigDecimal lineTotal
    ) {
    }

    public record RefundRequest(
            @NotNull @Positive BigDecimal amount,
            @NotBlank String refundType,
            @NotBlank @Size(max = 400) String reason,
            @NotBlank String reasonCode,
            @NotBlank String mode,
            Long paymentId,
            boolean restock,
            List<@NotNull @Valid ReturnLine> returnLines
    ) {
    }

    public record ReturnLine(
            @NotNull Long orderItemId,
            @Positive int quantity
    ) {
    }

    public record RefundResponse(
            Long id, String refundNo, Long orderId, String orderNo, String refundType,
            BigDecimal amount, String reason, String reasonCode, String mode, String status,
            String creditNoteNo, Long requestedBy, String requestedByName, Instant approvedAt,
            Instant processedAt, boolean restock, Instant createdAt
    ) {
    }

    public record CouponRequest(
            @NotBlank @Size(max = 40) String code,
            @Size(max = 300) String description,
            @NotBlank String discountType,
            @NotNull @Positive BigDecimal discountValue,
            BigDecimal maxDiscount,
            @PositiveOrZero BigDecimal minOrderValue,
            @NotNull LocalDate validFrom,
            @NotNull LocalDate validTill,
            Integer usageLimit,
            int usageLimitPerPatient,
            String appliesTo,
            Long appliesRefId,
            boolean active
    ) {
    }

    public record CouponResponse(
            Long id, String code, String description, String discountType, BigDecimal discountValue,
            BigDecimal maxDiscount, BigDecimal minOrderValue, LocalDate validFrom,
            LocalDate validTill, Integer usageLimit, int usedCount, String appliesTo, boolean active
    ) {
    }

    public record OrderStatusHistoryItem(
            Long id, String fromStatus, String toStatus, Long changedBy, String changedByName,
            Instant changedAt, String note
    ) {
    }

    /** What the order screen shows before saving: price, tax and stock per line. */
    public record OrderPreview(
            BigDecimal subtotal, BigDecimal discount, BigDecimal couponDiscount, BigDecimal tax,
            BigDecimal deliveryFee, BigDecimal roundOff, BigDecimal total,
            boolean requiresPrescription, boolean rxSatisfied, String rxMessage,
            List<PreviewLine> lines
    ) {
    }

    public record PreviewLine(
            Long medicineId, String medicineName, int quantity, int availableStock,
            BigDecimal unitPrice, BigDecimal gstRate, BigDecimal lineTotal,
            boolean prescriptionRequired, boolean inStock, String warning
    ) {
    }

    public record GstSummaryResponse(
            LocalDate from, LocalDate to, long invoiceCount, BigDecimal taxableValue,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst, BigDecimal totalTax,
            BigDecimal grandTotal, List<HsnSummaryRow> hsnRows
    ) {
    }

    public record HsnSummaryRow(
            String hsnCode, BigDecimal gstRate, int quantity, BigDecimal taxableValue,
            BigDecimal cgst, BigDecimal sgst, BigDecimal igst
    ) {
    }
}
