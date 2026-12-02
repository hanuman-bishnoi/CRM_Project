package com.agency.crm.prescription.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PrescriptionDtos {

    private PrescriptionDtos() {
    }

    public record PrescriptionRequest(
            @NotNull Long patientId,
            Long familyMemberId,
            Long doctorId,
            @Size(max = 150) String doctorNameRaw,
            @Size(max = 60) String doctorRegNoRaw,
            @Size(max = 180) String clinicNameRaw,
            Long fileId,
            String source,
            String uploadChannel,
            LocalDate issuedOn,
            LocalDate validTill,
            @Size(max = 600) String diagnosis,
            String notes,
            @PositiveOrZero int refillsAllowed,
            @Valid List<PrescriptionItemRequest> items
    ) {
    }

    public record PrescriptionItemRequest(
            Long medicineId,
            @NotBlank @Size(max = 200) String medicineNameRaw,
            @Size(max = 60) String strength,
            @Size(max = 40) String form,
            @Size(max = 120) String dosage,
            @Size(max = 60) String frequency,
            @Positive Integer durationDays,
            @PositiveOrZero BigDecimal quantity,
            @Size(max = 300) String instructions,
            boolean substitutable
    ) {
    }

    public record PrescriptionResponse(
            Long id, String prescriptionNo, Long patientId, String patientName, String patientPhone,
            Long familyMemberId, Long doctorId, String doctorName, String doctorRegNo,
            String clinicName, Long fileId, String source, String uploadChannel,
            LocalDate issuedOn, LocalDate validTill, String diagnosis, String notes,
            String status, Long verifiedBy, String verifiedByName, Instant verifiedAt,
            String rejectionReason, boolean scheduleH, boolean scheduleH1,
            int refillsAllowed, int refillsUsed, boolean validNow,
            List<PrescriptionItemResponse> items, Instant createdAt
    ) {
    }

    public record PrescriptionItemResponse(
            Long id, Long medicineId, String medicineName, String medicineNameRaw, String strength,
            String form, String dosage, String frequency, Integer durationDays, BigDecimal quantity,
            String instructions, boolean substitutable, boolean verified, String verificationNote,
            String scheduleType, boolean prescriptionRequired, int availableStock
    ) {
    }

    public record QueueItem(
            Long id, String prescriptionNo, Long patientId, String patientName, String patientPhone,
            String status, int itemCount, boolean hasScheduleH1, Instant uploadedAt,
            long waitingMinutes, String uploadChannel
    ) {
    }

    /** The pharmacist's decision (blueprint screen for the review queue). */
    public record VerifyRequest(
            @NotBlank String decision,
            @Size(max = 2000) String reason,
            LocalDate validTill,
            @PositiveOrZero Integer refillsAllowed,
            Integer timeTakenSeconds,
            List<ItemVerification> itemVerifications,
            @Size(max = 1000) String flaggedInteractions
    ) {
    }

    public record ItemVerification(
            @NotNull Long itemId,
            Long medicineId,
            boolean verified,
            @Size(max = 300) String note
    ) {
    }

    public record VerificationResponse(
            Long id, Long prescriptionId, Long pharmacistId, String pharmacistName,
            String pharmacistRegNo, String decision, String reason, int checkedItems,
            String flaggedInteractions, boolean allergyConflictFound, Instant decidedAt
    ) {
    }

    public record StatusHistoryItem(
            Long id, String fromStatus, String toStatus, Long changedBy, String changedByName,
            Instant changedAt, String note
    ) {
    }

    /** Warnings the pharmacist should see before deciding. */
    public record VerificationContext(
            PrescriptionResponse prescription,
            List<String> allergyWarnings,
            List<String> scheduleWarnings,
            List<String> stockWarnings,
            List<StatusHistoryItem> history,
            List<VerificationResponse> previousDecisions
    ) {
    }

    public record DoctorRequest(
            Long userId,
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Size(max = 60) String registrationNo,
            @Size(max = 120) String registrationCouncil,
            @Size(max = 200) String qualification,
            @Size(max = 120) String speciality,
            @Size(max = 20) String phone,
            @Size(max = 150) String email,
            @Size(max = 180) String clinicName,
            @Size(max = 300) String clinicAddress,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @PositiveOrZero BigDecimal consultationFee,
            @PositiveOrZero BigDecimal payoutPercent,
            boolean internal,
            boolean canEPrescribe,
            boolean active
    ) {
    }

    public record DoctorResponse(
            Long id, Long userId, String name, String registrationNo, String registrationCouncil,
            String qualification, String speciality, String phone, String email, String clinicName,
            String city, BigDecimal consultationFee, BigDecimal payoutPercent, boolean internal,
            boolean canEPrescribe, boolean verified, boolean active
    ) {
    }

    /** Result of the Rx gate for an order line. */
    public record RxCheckResult(
            boolean allowed,
            String reason,
            Long prescriptionId,
            List<String> blockedMedicines
    ) {
    }
}
