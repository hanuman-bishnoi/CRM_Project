package com.agency.crm.task.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class TaskDtos {

    private TaskDtos() {
    }

    public record TaskRequest(
            @NotBlank @Size(max = 200) String title,
            String description,
            Long assignedTo,
            String priority,
            String taskType,
            Instant dueAt,
            Long parentTaskId,
            String refType,
            Long refId,
            Long branchId,
            boolean recurring,
            @Size(max = 120) String recurrenceRule,
            Integer reminderMinutesBefore
    ) {
    }

    public record TaskResponse(
            Long id, String title, String description, Long assignedTo, String assignedToName,
            Long assignedBy, String assignedByName, String priority, String status, String taskType,
            Instant dueAt, boolean overdue, Instant startedAt, Instant completedAt,
            String completionNote, Long parentTaskId, String refType, Long refId,
            boolean recurring, String recurrenceRule, LocalDate nextRunOn,
            Integer reminderMinutesBefore, int commentCount, int attachmentCount,
            List<SubtaskItem> subtasks, Instant createdAt
    ) {
    }

    public record SubtaskItem(Long id, String title, String status, Instant dueAt) {
    }

    public record TaskListItem(
            Long id, String title, Long assignedTo, String assignedToName, String priority,
            String status, String taskType, Instant dueAt, boolean overdue, String refType,
            Long refId, Instant createdAt
    ) {
    }

    public record UpdateTaskStatusRequest(
            @NotBlank String status,
            @Size(max = 2000) String completionNote
    ) {
    }

    public record CommentRequest(
            @NotBlank @Size(max = 4000) String comment,
            List<Long> mentions
    ) {
    }

    public record CommentResponse(
            Long id, String comment, List<Long> mentions, Long createdBy, String createdByName,
            Instant createdAt
    ) {
    }

    public record AttachmentResponse(
            Long id, Long fileId, String caption, Long createdBy, Instant createdAt
    ) {
    }

    public record WorkloadItem(Long userId, String userName, long openTasks, long overdueTasks) {
    }

    public record DailyReportRequest(
            LocalDate reportDate,
            @NotBlank @Size(max = 4000) String workSummary,
            @Size(max = 2000) String blockers,
            @Size(max = 2000) String planForTomorrow,
            /** Optional manual overrides; otherwise the counters are auto-filled. */
            @PositiveOrZero Integer visitsDone
    ) {
    }

    public record DailyReportResponse(
            Long id, Long userId, String userName, LocalDate reportDate, int callsMade,
            int callsConnected, int talkTimeMinutes, int leadsAdded, int followUpsDone,
            int tasksCompleted, int visitsDone, int ordersCreated, BigDecimal orderValue,
            String workSummary, String blockers, String planForTomorrow, String status,
            Long reviewedBy, String reviewedByName, Instant reviewedAt, String reviewerComment,
            Instant submittedAt
    ) {
    }

    public record ReviewDsrRequest(
            @NotNull @Size(max = 2000) String comment
    ) {
    }

    /** Auto-filled activity counts shown on the DSR form before submit. */
    public record DsrPrefill(
            LocalDate reportDate, int callsMade, int callsConnected, int talkTimeMinutes,
            int leadsAdded, int followUpsDone, int tasksCompleted, int ordersCreated,
            BigDecimal orderValue
    ) {
    }
}
