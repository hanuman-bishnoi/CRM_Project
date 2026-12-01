package com.agency.crm.telecaller.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TelecallerDtos {

    private TelecallerDtos() {
    }

    /** The 30 second call log form from blueprint screen TC-02. */
    public record LogCallRequest(
            Long leadId,
            Long patientId,
            @NotNull Instant startedAt,
            Instant endedAt,
            @PositiveOrZero @Min(0) Integer durationSec,
            @NotBlank String status,
            Long dispositionId,
            @Size(max = 4000) String notes,
            String direction,
            @Pattern(regexp = "^[0-9+\\-\\s]{0,20}$") String toNumber,
            Long campaignId,
            Long scriptId,
            /** Optional: schedule the next follow-up in the same request. */
            Instant nextFollowUpAt,
            @Size(max = 200) String followUpPurpose,
            /** Optional: move the lead to this status after the call. */
            Long newLeadStatusId
    ) {
    }

    public record CallLogResponse(
            Long id,
            Long leadId,
            String leadName,
            Long patientId,
            Long userId,
            String userName,
            String direction,
            String fromNumber,
            String toNumber,
            Instant startedAt,
            Instant endedAt,
            int durationSec,
            String status,
            Long dispositionId,
            String dispositionName,
            String notes,
            Long recordingId,
            boolean hasRecording,
            Long campaignId,
            Instant createdAt
    ) {
    }

    public record CallTotals(long totalCalls, long connected, long talkTimeSeconds, double connectedPercent) {
    }

    public record RecordingResponse(
            Long id,
            Long fileId,
            String originalName,
            String mimeType,
            long sizeBytes,
            Integer durationSec,
            boolean consentCaptured,
            Instant uploadedAt,
            String uploadedByName
    ) {
    }

    public record FollowUpRequest(
            Long leadId,
            Long patientId,
            Long assignedTo,
            @NotNull Instant scheduledAt,
            String followUpType,
            @Size(max = 200) String purpose,
            Integer remindBeforeMinutes
    ) {
    }

    public record CompleteFollowUpRequest(
            @Size(max = 2000) String outcomeNotes,
            Long callLogId,
            Instant nextFollowUpAt
    ) {
    }

    public record FollowUpResponse(
            Long id,
            Long leadId,
            String leadName,
            String leadPhone,
            Long patientId,
            Long assignedTo,
            String assignedToName,
            Instant scheduledAt,
            String followUpType,
            String purpose,
            String status,
            boolean overdue,
            Instant completedAt,
            String outcomeNotes
    ) {
    }

    public record DispositionRequest(
            @NotBlank @Size(max = 80) String name,
            @NotBlank @Size(max = 40) String code,
            @NotBlank String outcomeType,
            boolean requiresFollowUp,
            Long mapsToStatusId,
            int sortOrder,
            boolean active
    ) {
    }

    public record DispositionResponse(
            Long id, String name, String code, String outcomeType, boolean requiresFollowUp,
            Long mapsToStatusId, int sortOrder, boolean active, long usageCount
    ) {
    }

    public record ScriptRequest(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 60) String category,
            @NotBlank String bodyHtml,
            List<String> variables,
            @Size(max = 2000) String complianceNote,
            boolean active
    ) {
    }

    public record ScriptResponse(
            Long id, String title, String category, String bodyHtml, List<String> variables,
            int versionNo, String complianceNote, boolean active, Instant updatedAt
    ) {
    }

    public record CampaignRequest(
            @NotBlank @Size(max = 150) String name,
            @Size(max = 400) String description,
            Long scriptId,
            Long teamId,
            Integer targetCalls,
            LocalDate startDate,
            LocalDate endDate
    ) {
    }

    public record CampaignLeadSelection(
            List<Long> leadIds,
            List<Long> statusIds,
            List<Long> sourceIds,
            String city,
            Instant createdFrom,
            Instant createdTo,
            Integer maxLeads,
            @NotEmpty List<Long> assignToUserIds
    ) {
    }

    public record CampaignResponse(
            Long id, String name, String description, Long scriptId, String scriptTitle,
            Long teamId, Integer targetCalls, LocalDate startDate, LocalDate endDate,
            String status, int totalLeads, int calledLeads, int connectedLeads,
            double progressPercent, Instant createdAt
    ) {
    }

    public record CampaignAgentProgress(
            Long userId, String userName, long assigned, long called, long connected
    ) {
    }

    public record AgentDaySummary(
            Long userId,
            String userName,
            long callsToday,
            long connectedToday,
            long talkTimeMinutes,
            double connectedPercent,
            long followUpsDue,
            long followUpsOverdue,
            long followUpsDone,
            long leadsInQueue
    ) {
    }

    public record MyDayResponse(
            AgentDaySummary summary,
            List<FollowUpResponse> overdueFollowUps,
            List<FollowUpResponse> todayFollowUps
    ) {
    }
}
