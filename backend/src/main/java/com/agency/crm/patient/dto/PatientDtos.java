package com.agency.crm.patient.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PatientDtos {

    private PatientDtos() {
    }

    private static final String PHONE = "^[6-9]\\d{9}$";

    public record PatientRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank @Pattern(regexp = PHONE, message = "Invalid mobile number") String phone,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid alternate number") String altPhone,
            @Email @Size(max = 150) String email,
            String gender,
            LocalDate dateOfBirth,
            Integer ageYears,
            @Size(max = 5) String bloodGroup,
            BigDecimal heightCm,
            BigDecimal weightKg,
            Long leadId,
            Long assignedTo,
            Long branchId,
            boolean chronic,
            @Size(max = 300) String chronicSummary,
            @Size(max = 20) String preferredLanguage,
            @Size(max = 40) String preferredCallTime,
            String notes,
            AddressRequest address
    ) {
    }

    public record PatientResponse(
            Long id, String patientCode, String name, String phone, String altPhone, String email,
            String gender, LocalDate dateOfBirth, Integer ageYears, String bloodGroup,
            BigDecimal heightCm, BigDecimal weightKg, Long leadId, Long primaryAddressId,
            Long assignedTo, String assignedToName, Long branchId, boolean chronic,
            String chronicSummary, String preferredLanguage, String preferredCallTime,
            int totalOrders, BigDecimal lifetimeValue, Instant lastOrderAt, String status,
            List<AddressResponse> addresses, Instant createdAt
    ) {
    }

    public record PatientListItem(
            Long id, String patientCode, String name, String phone, String city,
            boolean chronic, int totalOrders, BigDecimal lifetimeValue,
            Instant lastOrderAt, String status, String assignedToName
    ) {
    }

    public record AddressRequest(
            String label,
            @Size(max = 120) String contactName,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String contactPhone,
            @NotBlank @Size(max = 200) String line1,
            @Size(max = 200) String line2,
            @Size(max = 150) String landmark,
            @NotBlank @Size(max = 80) String city,
            @NotBlank @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{2}$|^$") String stateCode,
            @NotBlank @Pattern(regexp = "^\\d{6}$", message = "PIN code must be 6 digits") String pincode,
            BigDecimal latitude,
            BigDecimal longitude,
            boolean defaultAddress,
            @Size(max = 300) String deliveryInstructions
    ) {
    }

    public record AddressResponse(
            Long id, String label, String contactName, String contactPhone, String line1, String line2,
            String landmark, String city, String state, String stateCode, String pincode,
            boolean defaultAddress, String deliveryInstructions, String formatted
    ) {
    }

    public record FamilyMemberRequest(
            @NotBlank @Size(max = 150) String name,
            @NotBlank String relation,
            String gender,
            LocalDate dateOfBirth,
            Integer ageYears,
            @Pattern(regexp = PHONE + "|^$", message = "Invalid mobile number") String phone,
            boolean canOrderFor,
            boolean createPatientRecord
    ) {
    }

    public record FamilyMemberResponse(
            Long id, Long memberPatientId, String name, String relation, String gender,
            LocalDate dateOfBirth, Integer ageYears, String phone, boolean canOrderFor
    ) {
    }

    public record ConditionRequest(
            @NotBlank @Size(max = 200) String conditionName,
            @Size(max = 30) String conditionCode,
            String severity,
            LocalDate diagnosedOn,
            boolean chronic,
            String notes
    ) {
    }

    public record ConditionResponse(
            Long id, String conditionName, String conditionCode, String severity,
            LocalDate diagnosedOn, boolean chronic, boolean active, String notes, String recordedByName
    ) {
    }

    public record AllergyRequest(
            @NotBlank @Size(max = 200) String allergen,
            @NotBlank String allergyType,
            @Size(max = 200) String reaction,
            @NotBlank String severity,
            Long saltId
    ) {
    }

    public record AllergyResponse(
            Long id, String allergen, String allergyType, String reaction, String severity,
            Long saltId, boolean active, String recordedByName
    ) {
    }

    public record ConsentRequest(
            @NotBlank String consentType,
            @NotNull Boolean granted,
            @Size(max = 300) String purpose,
            String channel,
            @Size(max = 20) String policyVersion,
            Long evidenceFileId
    ) {
    }

    public record WithdrawConsentRequest(
            @NotBlank String consentType,
            @NotBlank @Size(max = 300) String reason
    ) {
    }

    public record ConsentResponse(
            Long id, String consentType, boolean granted, String purpose, String channel,
            Instant grantedAt, Instant withdrawnAt, String withdrawalReason,
            String policyVersion, boolean active
    ) {
    }

    public record ConvertFromLeadRequest(
            @NotNull Long leadId,
            AddressRequest address,
            boolean keepAssignee,
            boolean chronic
    ) {
    }

    /** Everything the telecaller's patient panel needs in one call. */
    public record PatientSummary(
            PatientResponse patient,
            List<ConditionResponse> conditions,
            List<AllergyResponse> allergies,
            List<ConsentResponse> consents,
            List<FamilyMemberResponse> familyMembers,
            long prescriptionCount,
            long orderCount,
            long activeRefills
    ) {
    }
}
