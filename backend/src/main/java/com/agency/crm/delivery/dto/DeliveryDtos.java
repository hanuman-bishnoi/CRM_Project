package com.agency.crm.delivery.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class DeliveryDtos {

    private DeliveryDtos() {
    }

    private static final String PHONE = "^[6-9]\\d{9}$";

    public record AgentRequest(
            String agentType,
            @NotBlank @Size(max = 150) String name,
            Long userId,
            Long employeeId,
            @Size(max = 150) String courierCompany,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String phone,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String altPhone,
            @Size(max = 30) String vehicleType,
            @Size(max = 20) String vehicleNumber,
            @Size(max = 40) String licenseNo,
            @Size(max = 400) String serviceAreas,
            Long branchId,
            boolean canCollectCod,
            @PositiveOrZero BigDecimal codLimit,
            boolean active
    ) {
    }

    public record AgentResponse(
            Long id, String agentType, String name, String courierCompany, String phone,
            String vehicleType, String vehicleNumber, String serviceAreas, boolean canCollectCod,
            BigDecimal codLimit, boolean active, long activeShipments
    ) {
    }

    public record CreateShipmentRequest(
            Long agentId,
            @Size(max = 150) String courierName,
            @Size(max = 80) String trackingNumber,
            String deliveryType,
            @Size(max = 400) String deliveryNotes
    ) {
    }

    public record UpdateShipmentRequest(
            Long agentId,
            @Size(max = 150) String courierName,
            @Size(max = 80) String trackingNumber,
            @Size(max = 400) String deliveryNotes
    ) {
    }

    public record ShipmentStatusRequest(
            @NotBlank String status,
            @Size(max = 200) String locationNote,
            @Size(max = 400) String note,
            String failureCode,
            @Size(max = 300) String failureReason,
            LocalDate nextAttemptDate,
            @PositiveOrZero BigDecimal codCollected
    ) {
    }

    public record ShipmentResponse(
            Long id, String shipmentNo, Long orderId, String orderNo, Long agentId, String agentName,
            String courierName, String trackingNumber, String deliveryType, boolean coldChain,
            String status, int attemptCount, String failureReason, String failureCode,
            LocalDate nextAttemptDate, String recipientName, String recipientPhone,
            String deliveryAddress, String pincode, BigDecimal codAmount, BigDecimal codCollected,
            String deliveryNotes, Instant packedAt, Instant dispatchedAt, Instant outForDeliveryAt,
            Instant deliveredAt, boolean hasProof, Instant createdAt
    ) {
    }

    public record StatusHistoryItem(
            Long id, String fromStatus, String toStatus, Long changedBy, String changedByName,
            Instant changedAt, String locationNote, String note
    ) {
    }

    public record ProofRequest(
            @NotBlank String proofType,
            @Size(max = 150) String receivedByName,
            @Size(max = 40) String relation,
            /** Base64 PNG from the signature pad, as an alternative to uploading a file. */
            String signatureData,
            BigDecimal latitude,
            BigDecimal longitude,
            @Size(max = 300) String notes
    ) {
    }

    public record ProofResponse(
            Long id, String proofType, Long fileId, boolean hasSignature, String receivedByName,
            String relation, Instant capturedAt, Long capturedBy, String notes
    ) {
    }

    public record ReturnPickupRequest(
            @NotNull Long orderId,
            Long shipmentId,
            Long refundId,
            Long agentId,
            @NotBlank @Size(max = 300) String reason,
            String reasonCode,
            LocalDate scheduledOn
    ) {
    }

    public record ReturnInspectionRequest(
            @NotBlank String condition,
            boolean restockable,
            @Size(max = 400) String notes
    ) {
    }

    public record ReturnPickupResponse(
            Long id, String pickupNo, Long orderId, String orderNo, Long shipmentId, Long refundId,
            Long agentId, String agentName, String reason, String reasonCode, LocalDate scheduledOn,
            Instant pickedUpAt, Instant receivedAt, String status, String conditionOnReceipt,
            boolean restockable, Instant restockedAt, String notes
    ) {
    }

    /** Dashboard view for the delivery coordinator (blueprint DB-10). */
    public record DeliveryDashboard(
            Map<String, Long> shipmentsByStatus, long failedDeliveries, long returnsPending,
            long deliveredToday, long outForDelivery, BigDecimal codToCollect
    ) {
    }

    public record AgentCodSummary(Long agentId, String agentName, long deliveries,
                                  BigDecimal codExpected, BigDecimal codCollected,
                                  BigDecimal outstanding) {
    }

    public record ShipmentBoard(List<ShipmentResponse> packed, List<ShipmentResponse> dispatched,
                                List<ShipmentResponse> outForDelivery, List<ShipmentResponse> failed) {
    }
}
