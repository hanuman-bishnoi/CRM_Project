package com.agency.crm.sales.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SalesDtos {

    private SalesDtos() {
    }

    private static final String PHONE = "^[6-9]\\d{9}$";

    // ----------------------------------------------------------- customers

    public record CustomerRequest(
            @NotBlank @Size(max = 150) String name,
            String customerType,
            @NotBlank @Pattern(regexp = PHONE, message = "Invalid mobile number") String phone,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid alternate number") String altPhone,
            @Email @Size(max = 150) String email,
            @Pattern(regexp = "^[0-9A-Z]{15}$|^$", message = "Invalid GSTIN") String gstin,
            @Pattern(regexp = "^[A-Z]{5}\\d{4}[A-Z]$|^$", message = "Invalid PAN") String pan,
            @Size(max = 60) String drugLicenseNo,
            @Size(max = 300) String billingAddress,
            @Size(max = 300) String shippingAddress,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{2}$|^$") String stateCode,
            @Pattern(regexp = "^\\d{6}$|^$", message = "PIN code must be 6 digits") String pincode,
            @PositiveOrZero BigDecimal creditLimit,
            @PositiveOrZero int creditDays,
            Long ownerId,
            Long branchId,
            Long leadId,
            boolean active
    ) {
    }

    public record CustomerResponse(
            Long id, String name, String customerType, String phone, String altPhone, String email,
            String gstin, String pan, String drugLicenseNo, String billingAddress,
            String shippingAddress, String city, String state, String stateCode, String pincode,
            BigDecimal creditLimit, int creditDays, Long ownerId, String ownerName, Long branchId,
            Long leadId, boolean active, long openDeals, BigDecimal openDealValue, Instant createdAt
    ) {
    }

    public record ContactRequest(
            @NotBlank @Size(max = 120) String name,
            @Size(max = 100) String designation,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String phone,
            @Email @Size(max = 150) String email,
            boolean primaryContact,
            @Size(max = 400) String notes
    ) {
    }

    public record ContactResponse(
            Long id, Long customerId, String name, String designation, String phone, String email,
            boolean primaryContact, String notes
    ) {
    }

    // ------------------------------------------------------------ pipeline

    public record StageRequest(
            @NotBlank @Size(max = 100) String name,
            int sortOrder,
            @PositiveOrZero int probability,
            @NotBlank String stageType
    ) {
    }

    public record StageResponse(
            Long id, Long pipelineId, String name, int sortOrder, int probability, String stageType,
            long dealCount, BigDecimal totalValue
    ) {
    }

    public record PipelineResponse(Long id, String name, boolean defaultPipeline, boolean active,
                                   List<StageResponse> stages) {
    }

    public record DealRequest(
            @NotBlank @Size(max = 180) String title,
            Long customerId,
            Long leadId,
            Long pipelineId,
            Long stageId,
            Long ownerId,
            Long branchId,
            @NotNull @PositiveOrZero BigDecimal value,
            Integer probability,
            LocalDate expectedCloseOn,
            String notes
    ) {
    }

    public record DealResponse(
            Long id, String title, Long customerId, String customerName, Long leadId,
            Long pipelineId, Long stageId, String stageName, Long ownerId, String ownerName,
            BigDecimal value, int probability, BigDecimal weightedValue, LocalDate expectedCloseOn,
            String status, String lostReason, String notes, Instant closedAt, Instant createdAt
    ) {
    }

    public record MoveStageRequest(
            @NotNull Long stageId,
            @Size(max = 300) String note
    ) {
    }

    public record CloseDealRequest(
            @NotBlank String outcome,
            @Size(max = 250) String reason
    ) {
    }

    public record BoardColumn(StageResponse stage, List<DealResponse> deals) {
    }

    public record StageHistoryItem(
            Long id, Long fromStageId, String fromStageName, Long toStageId, String toStageName,
            Long changedBy, String changedByName, Instant changedAt, Integer daysInStage, String note
    ) {
    }

    // ------------------------------------------------------------ products

    public record ProductRequest(
            @NotBlank @Size(max = 60) String sku,
            @NotBlank @Size(max = 180) String name,
            String productType,
            String description,
            @Size(max = 20) String unit,
            @NotNull @PositiveOrZero BigDecimal price,
            @PositiveOrZero BigDecimal gstRate,
            @Size(max = 10) String hsnSac,
            boolean active
    ) {
    }

    public record ProductResponse(
            Long id, String sku, String name, String productType, String description, String unit,
            BigDecimal price, BigDecimal gstRate, String hsnSac, boolean active
    ) {
    }

    // ---------------------------------------------------------- quotations

    public record QuotationRequest(
            @NotNull Long customerId,
            Long dealId,
            LocalDate quoteDate,
            LocalDate validTill,
            @NotEmpty @Valid List<QuotationItemRequest> items,
            @PositiveOrZero BigDecimal discountAmount,
            String terms,
            String notes
    ) {
    }

    public record QuotationItemRequest(
            Long productId,
            @NotBlank @Size(max = 300) String description,
            @Size(max = 10) String hsnSac,
            @NotNull BigDecimal quantity,
            @Size(max = 20) String unit,
            @NotNull @PositiveOrZero BigDecimal unitPrice,
            @PositiveOrZero BigDecimal discountPercent,
            @PositiveOrZero BigDecimal gstRate
    ) {
    }

    public record QuotationResponse(
            Long id, String quotationNo, Long customerId, String customerName, Long dealId,
            Long ownerId, String ownerName, LocalDate quoteDate, LocalDate validTill,
            BigDecimal subtotal, BigDecimal discountAmount, BigDecimal taxAmount, BigDecimal total,
            String status, String terms, String notes, Long pdfFileId, Instant sentAt,
            List<QuotationItemResponse> items
    ) {
    }

    public record QuotationItemResponse(
            Long id, Long productId, String description, String hsnSac, BigDecimal quantity,
            String unit, BigDecimal unitPrice, BigDecimal discountPercent, BigDecimal discountAmount,
            BigDecimal gstRate, BigDecimal taxAmount, BigDecimal lineTotal
    ) {
    }

    // -------------------------------------------------------------- visits

    public record CheckInRequest(
            Long visitId,
            Long customerId,
            Long leadId,
            @Size(max = 200) String purpose,
            @NotNull BigDecimal latitude,
            @NotNull BigDecimal longitude,
            @Size(max = 300) String address,
            Long selfieFileId
    ) {
    }

    public record CheckOutRequest(
            BigDecimal latitude,
            BigDecimal longitude,
            String outcome,
            @Size(max = 2000) String notes
    ) {
    }

    public record PlanVisitRequest(
            Long customerId,
            Long leadId,
            @Size(max = 200) String purpose,
            @NotNull Instant plannedAt,
            Long userId
    ) {
    }

    public record VisitResponse(
            Long id, Long userId, String userName, Long customerId, String customerName,
            Long leadId, String purpose, Instant plannedAt, Instant checkInAt,
            BigDecimal checkInLat, BigDecimal checkInLng, String checkInAddress,
            Instant checkOutAt, Integer durationMinutes, String outcome, String notes, String status
    ) {
    }

    // ------------------------------------------------------------ meetings

    public record MeetingRequest(
            @NotBlank @Size(max = 180) String title,
            String meetingType,
            Long customerId,
            Long leadId,
            Long dealId,
            List<Long> participantIds,
            @Size(max = 250) String location,
            @NotNull Instant startsAt,
            @NotNull Instant endsAt,
            String agenda
    ) {
    }

    public record MeetingResponse(
            Long id, String title, String meetingType, Long customerId, Long leadId, Long dealId,
            Long organizerId, String organizerName, List<Long> participantIds, String location,
            Instant startsAt, Instant endsAt, String agenda, String minutes, String status
    ) {
    }

    // ------------------------------------------------------------- targets

    public record TargetRequest(
            @NotBlank String targetType,
            Long userId,
            Long teamId,
            Long branchId,
            @NotBlank String metric,
            @NotBlank String periodType,
            @NotNull LocalDate periodStart,
            @NotNull LocalDate periodEnd,
            @NotNull @PositiveOrZero BigDecimal targetValue
    ) {
    }

    public record TargetResponse(
            Long id, String targetType, Long userId, String userName, Long teamId, Long branchId,
            String metric, String periodType, LocalDate periodStart, LocalDate periodEnd,
            BigDecimal targetValue, BigDecimal achievedValue, BigDecimal achievementPercent
    ) {
    }

    public record LeaderboardEntry(Long userId, String userName, BigDecimal target,
                                   BigDecimal achieved, BigDecimal percent, int rank) {
    }
}
