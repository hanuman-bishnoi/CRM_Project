package com.agency.crm.lead.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class LeadDtos {

    private LeadDtos() {
    }

    public static final String PHONE_REGEX = "^[6-9]\\d{9}$";

    /** Matches the example request in blueprint 8.2. */
    public record CreateLeadRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Invalid mobile number") String phone,
            @Pattern(regexp = PHONE_REGEX + "|^$", message = "Invalid alternate number") String altPhone,
            @Email @Size(max = 150) String email,
            @NotNull Long sourceId,
            Long statusId,
            Long assignedTo,
            Long branchId,
            Long teamId,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{6}$|^$", message = "PIN code must be 6 digits") String pincode,
            @Size(max = 300) String address,
            @Size(max = 500) String requirement,
            @PositiveOrZero BigDecimal budget,
            Instant nextFollowUpAt,
            List<Long> tagIds,
            Map<String, Object> customFields,
            /** Set true to create anyway when a duplicate phone was flagged. */
            boolean forceCreate
    ) {
    }

    public record UpdateLeadRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Pattern(regexp = PHONE_REGEX, message = "Invalid mobile number") String phone,
            @Pattern(regexp = PHONE_REGEX + "|^$", message = "Invalid alternate number") String altPhone,
            @Email @Size(max = 150) String email,
            Long sourceId,
            Long branchId,
            Long teamId,
            @Size(max = 80) String city,
            @Size(max = 80) String state,
            @Pattern(regexp = "^\\d{6}$|^$", message = "PIN code must be 6 digits") String pincode,
            @Size(max = 300) String address,
            @Size(max = 500) String requirement,
            @PositiveOrZero BigDecimal budget,
            List<Long> tagIds,
            Map<String, Object> customFields
    ) {
    }

    public record LeadResponse(
            Long id,
            String name,
            String phone,
            String altPhone,
            String email,
            Long sourceId,
            String sourceName,
            Long statusId,
            String statusName,
            String statusColor,
            String stageType,
            Long assignedTo,
            String assignedToName,
            Long branchId,
            Long teamId,
            String city,
            String state,
            String pincode,
            String address,
            String requirement,
            BigDecimal budget,
            int score,
            Instant nextFollowUpAt,
            Instant lastContactedAt,
            Instant convertedAt,
            Long patientId,
            Long customerId,
            String lostReason,
            List<TagResponse> tags,
            Map<String, Object> customFields,
            Instant createdAt,
            Instant updatedAt
    ) {
    }

    public record LeadListItem(
            Long id,
            String name,
            String phone,
            String sourceName,
            Long statusId,
            String statusName,
            String statusColor,
            Long assignedTo,
            String assignedToName,
            String city,
            Instant lastContactedAt,
            Instant nextFollowUpAt,
            boolean followUpOverdue,
            Instant createdAt
    ) {
    }

    public record ChangeStatusRequest(
            @NotNull Long statusId,
            @Size(max = 200) String reason
    ) {
    }

    public record AssignRequest(
            @NotNull Long userId,
            @Size(max = 200) String reason
    ) {
    }

    public record BulkAssignRequest(
            @NotEmpty List<Long> leadIds,
            Long userId,
            Long teamId,
            /** true uses round-robin across the team instead of one user. */
            boolean roundRobin,
            @Size(max = 200) String reason
    ) {
    }

    public record BulkStatusRequest(
            @NotEmpty List<Long> leadIds,
            @NotNull Long statusId,
            @Size(max = 200) String reason
    ) {
    }

    public record AddNoteRequest(
            @NotBlank @Size(max = 4000) String note,
            boolean pinned
    ) {
    }

    public record NoteResponse(Long id, String note, boolean pinned, Long createdBy,
                               String createdByName, Instant createdAt) {
    }

    public record ScheduleFollowUpRequest(
            @NotNull @Future(message = "Follow-up must be in the future") Instant scheduledAt,
            @Size(max = 200) String purpose,
            String followUpType,
            Integer remindBeforeMinutes
    ) {
    }

    public record ActivityResponse(
            Long id, String activityType, String title, String detail,
            String refType, Long refId, Long createdBy, String createdByName, Instant occurredAt
    ) {
    }

    public record TagResponse(Long id, String name, String color) {
    }

    public record SaveTagRequest(
            @NotBlank @Size(max = 60) String name,
            @Size(max = 9) String color
    ) {
    }

    public record DuplicateCheckResponse(
            boolean duplicate,
            List<LeadListItem> matches,
            String matchedOn
    ) {
    }

    public record ConvertLeadRequest(
            /** PATIENT for the pharmacy flow, CUSTOMER for the sales flow. */
            @NotBlank String target,
            Long addressId,
            boolean keepAssignee
    ) {
    }

    public record ConvertLeadResponse(Long leadId, String target, Long createdId, String code) {
    }

    public record LeadSourceRequest(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Size(max = 40) String code,
            @NotBlank String channel,
            int sortOrder,
            boolean active
    ) {
    }

    public record LeadSourceResponse(Long id, String name, String code, String channel,
                                     int sortOrder, boolean active, long leadCount) {
    }

    public record LeadStatusRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Size(max = 40) String code,
            @Size(max = 9) String color,
            int sortOrder,
            @NotBlank String stageType,
            boolean defaultStatus,
            boolean closed,
            boolean requiresReason,
            boolean active
    ) {
    }

    public record LeadStatusResponse(Long id, String name, String code, String color, int sortOrder,
                                     String stageType, boolean defaultStatus, boolean closed,
                                     boolean requiresReason, boolean active, long leadCount) {
    }

    public record CustomFieldRequest(
            @NotBlank String entityType,
            @NotBlank @Size(max = 60) @Pattern(regexp = "^[a-z][a-z0-9_]*$",
                    message = "Use lowercase letters, numbers and underscore") String fieldKey,
            @NotBlank @Size(max = 120) String label,
            @NotBlank String fieldType,
            List<String> options,
            boolean required,
            boolean unique,
            boolean showInList,
            int sortOrder,
            @Size(max = 200) String validationRegex,
            boolean active
    ) {
    }

    public record CustomFieldResponse(
            Long id, String entityType, String fieldKey, String label, String fieldType,
            List<String> options, boolean required, boolean unique, boolean showInList,
            int sortOrder, String validationRegex, boolean active
    ) {
    }

    public record ImportPreviewResponse(
            Long batchId,
            String fileName,
            List<String> columns,
            List<Map<String, String>> sampleRows,
            int totalRows,
            Map<String, String> suggestedMapping
    ) {
    }

    public record ImportMappingRequest(
            @NotNull Long batchId,
            @NotEmpty Map<String, String> columnMapping,
            Long defaultSourceId,
            Long assignToTeamId,
            String assignMode,
            Long assignUserId,
            boolean skipDuplicates
    ) {
    }

    public record ImportResultResponse(
            Long batchId,
            String status,
            int totalRows,
            int successRows,
            int failedRows,
            int duplicateRows,
            Long errorReportFileId,
            List<ImportErrorItem> firstErrors
    ) {
    }

    public record ImportErrorItem(int rowNumber, String column, String errorCode, String message) {
    }

    public record ImportValidationResponse(Long batchId, int totalRows, int validRows,
                                           int invalidRows, int duplicateRows, List<ImportErrorItem> firstErrors) {}
}
