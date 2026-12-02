package com.agency.crm.refill.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class RefillDtos {

    private RefillDtos() {
    }

    public record ScheduleRequest(
            @NotNull Long patientId,
            @NotNull Long medicineId,
            Long prescriptionId,
            /** One of 7, 15, 30, 45, 60 or 90. */
            @Positive Integer cycleDays,
            @Positive Integer quantityPerCycle,
            LocalDate lastDispensedOn,
            /** Optional; defaults to lastDispensedOn + cycleDays. */
            LocalDate nextRefillDate,
            @PositiveOrZero Integer reminderLeadDays,
            Long assignedTo,
            @Size(max = 400) String notes
    ) {
    }

    public record ScheduleResponse(
            Long id, Long patientId, String patientName, String patientPhone, Long medicineId,
            String medicineName, Long prescriptionId, Long lastOrderId, int cycleDays,
            int quantityPerCycle, LocalDate lastDispensedOn, LocalDate nextRefillDate,
            LocalDate reminderDate, int reminderLeadDays, Long assignedTo, String assignedToName,
            String status, String stopReason, int totalCyclesDone, int missedCycles,
            long daysUntilDue, boolean overdue, String notes
    ) {
    }

    public record StopRequest(@NotBlank @Size(max = 300) String reason) {
    }

    public record FromOrderRequest(
            @Positive Integer cycleDays,
            Long assignedTo
    ) {
    }

    public record ReminderResponse(
            Long id, Long refillScheduleId, Long campaignId, Long patientId, String patientName,
            String patientPhone, String medicineName, String reminderType, LocalDate dueDate,
            Long taskId, Long assignedTo, Instant contactedAt, String outcome, Long orderId,
            String outcomeNotes, String status
    ) {
    }

    public record OutcomeRequest(
            @NotBlank String outcome,
            Long orderId,
            Long callLogId,
            @Size(max = 400) String notes,
            /** For WILL_ORDER_LATER: when to ring again. */
            LocalDate callBackOn
    ) {
    }

    public record RepeatOrderRequest(
            @NotNull Long patientId,
            /** Empty means every active schedule of the patient that is due within its lead window. */
            List<Long> scheduleIds,
            Long addressId,
            boolean confirmNow,
            @Size(max = 400) String notes
    ) {
    }

    public record RepeatOrderResponse(Long orderId, String orderNo, int itemCount, String status,
                                      List<Long> scheduleIds) {
    }

    public record AdherenceRequest(
            Long refillScheduleId,
            Long medicineId,
            LocalDate checkDate,
            @NotBlank String level,
            @PositiveOrZero Integer dosesMissed,
            String reasonCode,
            @Size(max = 1000) String notes
    ) {
    }

    public record AdherenceResponse(
            Long id, Long patientId, Long refillScheduleId, Long medicineId, String medicineName,
            LocalDate checkDate, String level, Integer dosesMissed, String reasonCode, String notes,
            Long recordedBy, Instant createdAt
    ) {
    }

    public record CampaignRequest(
            @NotBlank @Size(max = 150) String name,
            String campaignType,
            Long templateId,
            /** Free-form JSON, for example {"chronicOnly":true,"lastOrderBeforeDays":60}. */
            String targetFilter,
            Long teamId,
            LocalDate startDate,
            LocalDate endDate
    ) {
    }

    public record CampaignResponse(
            Long id, String name, String campaignType, Long templateId, String targetFilter,
            Long teamId, LocalDate startDate, LocalDate endDate, String status, int totalTargets,
            int contactedCount, int convertedCount, double conversionPercent
    ) {
    }

    public record CampaignStatusRequest(@NotBlank String status) {
    }

    public record RefillDashboard(
            long dueToday, long dueNext7Days, long overdue, long activeSchedules,
            Map<String, Long> reminderOutcomes30d, double conversionPercent30d
    ) {
    }
}
