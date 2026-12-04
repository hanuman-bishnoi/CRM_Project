package com.agency.crm.task.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import com.agency.crm.task.dto.TaskDtos.AttachmentResponse;
import com.agency.crm.task.dto.TaskDtos.CommentRequest;
import com.agency.crm.task.dto.TaskDtos.CommentResponse;
import com.agency.crm.task.dto.TaskDtos.SubtaskItem;
import com.agency.crm.task.dto.TaskDtos.TaskListItem;
import com.agency.crm.task.dto.TaskDtos.TaskRequest;
import com.agency.crm.task.dto.TaskDtos.TaskResponse;
import com.agency.crm.task.dto.TaskDtos.UpdateTaskStatusRequest;
import com.agency.crm.task.dto.TaskDtos.WorkloadItem;
import com.agency.crm.task.entity.Task;
import com.agency.crm.task.entity.TaskAttachment;
import com.agency.crm.task.entity.TaskComment;
import com.agency.crm.task.repository.TaskAttachmentRepository;
import com.agency.crm.task.repository.TaskCommentRepository;
import com.agency.crm.task.repository.TaskRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Tasks, comments with @mentions, attachments, recurrence and reminders. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class TaskService {

    private static final List<Task.Status> OPEN_STATUSES =
            List.of(Task.Status.PENDING, Task.Status.IN_PROGRESS);

    private final TaskRepository taskRepository;
    private final TaskCommentRepository commentRepository;
    private final TaskAttachmentRepository attachmentRepository;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final NotificationService notificationService;
    private final FileService fileService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // -------------------------------------------------------------- writes

    @Transactional
    public TaskResponse create(TaskRequest request) {
        Long assignee = request.assignedTo() != null ? request.assignedTo()
                : SecurityUtils.requireUserId();
        if (!assignee.equals(SecurityUtils.currentUserId())) {
            dataScopeResolver.assertCanAccessOwner(assignee);
        }
        userRepository.findByIdAndDeletedAtIsNull(assignee)
                .orElseThrow(() -> new NotFoundException("User", assignee));

        Task task = new Task();
        apply(task, request, assignee);
        task.setAssignedBy(SecurityUtils.currentUserId());

        if (request.recurring()) {
            validateRecurrence(request.recurrenceRule());
            task.setNextRunOn(nextRunDate(LocalDate.now(), request.recurrenceRule()));
        }

        Task saved = taskRepository.save(task);
        notifyAssignee(saved);
        auditService.record("Task", saved.getId(), AuditLog.Action.CREATE,
                "Created task: " + saved.getTitle());
        return toResponse(saved);
    }

    @Transactional
    public TaskResponse update(Long id, TaskRequest request) {
        Task task = requireTask(id);
        assertCanEdit(task);

        Long previousAssignee = task.getAssignedTo();
        Long assignee = request.assignedTo() != null ? request.assignedTo() : previousAssignee;
        apply(task, request, assignee);

        Task saved = taskRepository.save(task);
        if (!assignee.equals(previousAssignee)) {
            notifyAssignee(saved);
        }
        return toResponse(saved);
    }

    @Transactional
    public TaskResponse updateStatus(Long id, UpdateTaskStatusRequest request) {
        Task task = requireTask(id);
        assertCanEdit(task);

        Task.Status target = parseStatus(request.status());
        if (task.getStatus() == target) {
            return toResponse(task);
        }
        if (task.getStatus() == Task.Status.DONE && target != Task.Status.DONE
                && !SecurityUtils.hasPermission("TASK_DELETE")) {
            throw new BusinessRuleException("TASK_DONE",
                    "A completed task can only be reopened by a manager");
        }

        Task.Status previous = task.getStatus();
        task.setStatus(target);

        if (target == Task.Status.IN_PROGRESS && task.getStartedAt() == null) {
            task.setStartedAt(Instant.now());
        }
        if (target == Task.Status.DONE) {
            task.setCompletedAt(Instant.now());
            task.setCompletionNote(request.completionNote());
            scheduleNextRecurrence(task);
        } else {
            task.setCompletedAt(null);
        }

        Task saved = taskRepository.save(task);

        if (target == Task.Status.DONE && saved.getAssignedBy() != null
                && !saved.getAssignedBy().equals(SecurityUtils.currentUserId())) {
            notificationService.notify(saved.getAssignedBy(), Notification.Type.TASK_ASSIGNED,
                    "Task completed: " + saved.getTitle(), request.completionNote(),
                    "TASK", saved.getId(), "/tasks/" + saved.getId(),
                    Notification.Severity.SUCCESS);
        }

        auditService.record("Task", id, AuditLog.Action.STATUS_CHANGE,
                previous + " -> " + target);
        return toResponse(saved);
    }

    @Transactional
    public void delete(Long id) {
        Task task = requireTask(id);
        if (!SecurityUtils.hasPermission("TASK_DELETE")
                && !task.getAssignedBy().equals(SecurityUtils.currentUserId())) {
            throw new BusinessRuleException("NOT_ALLOWED",
                    "Only the person who assigned the task, or a manager, can delete it");
        }
        task.softDelete();
        taskRepository.save(task);
        auditService.record("Task", id, AuditLog.Action.DELETE, "Deleted task: " + task.getTitle());
    }

    /** Lets other modules raise a task (refill reminders, approvals, stock alerts). */
    @Transactional
    public Task createSystemTask(String title, String description, Long assignedTo,
                                 Task.TaskType type, Task.Priority priority, Instant dueAt,
                                 String refType, Long refId) {
        Task task = new Task();
        task.setTitle(title);
        task.setDescription(description);
        task.setAssignedTo(assignedTo);
        task.setTaskType(type);
        task.setPriority(priority);
        task.setDueAt(dueAt);
        task.setRefType(refType);
        task.setRefId(refId);
        Task saved = taskRepository.save(task);

        notificationService.notify(assignedTo, Notification.Type.TASK_ASSIGNED, title, description,
                "TASK", saved.getId(), "/tasks/" + saved.getId());
        return saved;
    }

    private void apply(Task task, TaskRequest request, Long assignee) {
        task.setTitle(request.title().trim());
        task.setDescription(request.description());
        task.setAssignedTo(assignee);
        task.setPriority(parsePriority(request.priority()));
        task.setTaskType(parseType(request.taskType()));
        task.setDueAt(request.dueAt());
        task.setParentTaskId(request.parentTaskId());
        task.setRefType(request.refType());
        task.setRefId(request.refId());
        task.setBranchId(request.branchId());
        task.setRecurring(request.recurring());
        task.setRecurrenceRule(request.recurring() ? request.recurrenceRule() : null);
        task.setReminderMinutesBefore(request.reminderMinutesBefore());
    }

    // ------------------------------------------------------------ comments

    public List<CommentResponse> comments(Long taskId) {
        assertCanEdit(requireTask(taskId));
        return commentRepository.findByTaskIdAndDeletedAtIsNullOrderByCreatedAtAsc(taskId).stream()
                .map(this::toCommentResponse)
                .toList();
    }

    @Transactional
    public CommentResponse addComment(Long taskId, CommentRequest request) {
        Task task = requireTask(taskId);
        assertCanEdit(task);

        TaskComment comment = new TaskComment();
        comment.setTaskId(taskId);
        comment.setComment(request.comment().trim());
        comment.setMentions(writeJson(request.mentions()));
        TaskComment saved = commentRepository.save(comment);
        auditService.record("Task", taskId, AuditLog.Action.CREATE, "Added task comment");

        // Notify the other party plus anyone @mentioned.
        List<Long> recipients = new ArrayList<>();
        if (!task.getAssignedTo().equals(SecurityUtils.currentUserId())) {
            recipients.add(task.getAssignedTo());
        }
        if (task.getAssignedBy() != null
                && !task.getAssignedBy().equals(SecurityUtils.currentUserId())) {
            recipients.add(task.getAssignedBy());
        }
        if (request.mentions() != null) {
            request.mentions().stream()
                    .filter(userId -> !userId.equals(SecurityUtils.currentUserId()))
                    .forEach(recipients::add);
        }
        recipients.stream().distinct().forEach(userId ->
                notificationService.notify(userId, Notification.Type.TASK_COMMENT,
                        "Comment on: " + task.getTitle(), truncate(request.comment(), 200),
                        "TASK", taskId, "/tasks/" + taskId));

        return toCommentResponse(saved);
    }

    // --------------------------------------------------------- attachments

    public List<AttachmentResponse> attachments(Long taskId) {
        assertCanEdit(requireTask(taskId));
        return attachmentRepository.findByTaskIdAndDeletedAtIsNull(taskId).stream()
                .map(attachment -> new AttachmentResponse(attachment.getId(),
                        attachment.getFileId(), attachment.getCaption(),
                        attachment.getCreatedBy(), attachment.getCreatedAt()))
                .toList();
    }

    @Transactional
    public AttachmentResponse addAttachment(Long taskId, MultipartFile file, String caption) {
        assertCanEdit(requireTask(taskId));
        FileUpload stored = fileService.upload(file, FileUpload.Category.DOCUMENT, "TASK", taskId);

        TaskAttachment attachment = new TaskAttachment();
        attachment.setTaskId(taskId);
        attachment.setFileId(stored.getId());
        attachment.setCaption(caption);
        TaskAttachment saved = attachmentRepository.save(attachment);
        auditService.record("Task", taskId, AuditLog.Action.CREATE, "Added task attachment");

        return new AttachmentResponse(saved.getId(), saved.getFileId(), saved.getCaption(),
                saved.getCreatedBy(), saved.getCreatedAt());
    }

    @Transactional
    public void deleteAttachment(Long attachmentId) {
        TaskAttachment attachment = attachmentRepository.findByIdAndDeletedAtIsNull(attachmentId)
                .orElseThrow(() -> new NotFoundException("Attachment", attachmentId));
        assertCanEdit(requireTask(attachment.getTaskId()));
        attachment.softDelete();
        attachmentRepository.save(attachment);
        fileService.softDelete(attachment.getFileId());
        auditService.record("Task", attachment.getTaskId(), AuditLog.Action.DELETE, "Removed task attachment");
    }

    @Transactional
    public FileService.FileContent downloadAttachment(Long taskId, Long attachmentId) {
        assertCanEdit(requireTask(taskId));
        TaskAttachment attachment = attachmentRepository.findByIdAndDeletedAtIsNull(attachmentId)
                .filter(candidate -> taskId.equals(candidate.getTaskId()))
                .orElseThrow(() -> new NotFoundException("Attachment", attachmentId));
        return fileService.download(attachment.getFileId());
    }

    // ------------------------------------------------------------- queries

    public Page<TaskListItem> search(String query, Long assignedTo, Task.Status status,
                                     Task.Priority priority, String refType, Long refId,
                                     Boolean overdueOnly, Pageable pageable) {
        Specification<Task> specification = (root, criteriaQuery, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));

            if (assignedTo != null) {
                dataScopeResolver.assertCanAccessOwner(assignedTo);
                predicates.add(builder.equal(root.get("assignedTo"), assignedTo));
            } else {
                dataScopeResolver.visibleUserIds().ifPresent(ids -> predicates.add(ids.isEmpty()
                        ? builder.disjunction() : root.get("assignedTo").in(ids)));
            }
            if (query != null && !query.isBlank()) {
                predicates.add(builder.like(builder.lower(root.get("title")),
                        "%" + query.trim().toLowerCase() + "%"));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (priority != null) {
                predicates.add(builder.equal(root.get("priority"), priority));
            }
            if (refType != null) {
                predicates.add(builder.equal(root.get("refType"), refType));
            }
            if (refId != null) {
                predicates.add(builder.equal(root.get("refId"), refId));
            }
            if (Boolean.TRUE.equals(overdueOnly)) {
                predicates.add(builder.and(
                        root.get("status").in(OPEN_STATUSES),
                        builder.isNotNull(root.get("dueAt")),
                        builder.lessThan(root.get("dueAt"), Instant.now())));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return taskRepository.findAll(specification, pageable).map(this::toListItem);
    }

    public TaskResponse get(Long id) {
        Task task = requireTask(id);
        assertCanEdit(task);
        return toResponse(task);
    }

    public Page<TaskActivity> activity(Long id, Pageable pageable) {
        assertCanEdit(requireTask(id));
        return auditService.forEntity("Task", id, pageable)
                .map(log -> new TaskActivity(log.getId(), log.getAction(), log.getDescription(),
                        log.getUserName(), log.getCreatedAt()));
    }

    public record TaskActivity(Long id, AuditLog.Action action, String description, String userName, Instant createdAt) {}

    public List<TaskListItem> forEntity(String refType, Long refId) {
        return taskRepository.findByRefTypeAndRefIdAndDeletedAtIsNull(refType, refId).stream()
                .filter(this::canAccessTask)
                .map(this::toListItem)
                .toList();
    }

    /** Workload per member for the manager's team view. */
    public List<WorkloadItem> workload() {
        List<Long> userIds = dataScopeResolver.visibleUserIds().orElse(null);
        return taskRepository.workload(OPEN_STATUSES, userIds).stream()
                .map(row -> {
                    Long userId = (Long) row[0];
                    long open = ((Number) row[1]).longValue();
                    long overdue = taskRepository.countOverdueForUser(userId, OPEN_STATUSES,
                            Instant.now());
                    return new WorkloadItem(userId, userName(userId), open, overdue);
                })
                .toList();
    }

    public long openCount(Long userId) {
        return taskRepository.countOpenForUser(userId, OPEN_STATUSES);
    }

    public long overdueCount(Long userId) {
        return taskRepository.countOverdueForUser(userId, OPEN_STATUSES, Instant.now());
    }

    public long completedBetween(Long userId, Instant from, Instant to) {
        return taskRepository.countCompletedByUserBetween(userId, from, to);
    }

    // -------------------------------------------------------- job support

    /** Reminder job: in-app reminders for tasks whose window has opened. */
    @Transactional
    public int sendDueReminders() {
        Instant horizon = Instant.now().plus(Duration.ofHours(24));
        List<Task> candidates = taskRepository.findDueForReminder(OPEN_STATUSES, horizon);

        List<Long> reminded = new ArrayList<>();
        for (Task task : candidates) {
            Instant remindAt = task.getDueAt()
                    .minus(Duration.ofMinutes(task.getReminderMinutesBefore()));
            if (remindAt.isAfter(Instant.now())) {
                continue;
            }
            notificationService.notify(task.getAssignedTo(), Notification.Type.TASK_ASSIGNED,
                    "Task due: " + task.getTitle(), task.getDescription(),
                    "TASK", task.getId(), "/tasks/" + task.getId(),
                    task.getPriority() == Task.Priority.URGENT
                            ? Notification.Severity.DANGER : Notification.Severity.WARNING);
            reminded.add(task.getId());
        }
        if (!reminded.isEmpty()) {
            taskRepository.markRemindersSent(reminded, Instant.now());
        }
        return reminded.size();
    }

    /** Recurring task job: spawns the next instance of each due template. */
    @Transactional
    public int spawnRecurringTasks(LocalDate asOf) {
        List<Task> templates = taskRepository.findRecurringDue(asOf);
        int created = 0;

        for (Task template : templates) {
            Task instance = new Task();
            instance.setTitle(template.getTitle());
            instance.setDescription(template.getDescription());
            instance.setAssignedTo(template.getAssignedTo());
            instance.setAssignedBy(template.getAssignedBy());
            instance.setPriority(template.getPriority());
            instance.setTaskType(template.getTaskType());
            instance.setDueAt(asOf.atTime(18, 0).atZone(java.time.ZoneId.systemDefault()).toInstant());
            instance.setRefType(template.getRefType());
            instance.setRefId(template.getRefId());
            instance.setBranchId(template.getBranchId());
            instance.setRecurrenceParentId(template.getId());
            instance.setReminderMinutesBefore(template.getReminderMinutesBefore());
            taskRepository.save(instance);

            template.setNextRunOn(nextRunDate(asOf, template.getRecurrenceRule()));
            taskRepository.save(template);

            notificationService.notify(instance.getAssignedTo(), Notification.Type.TASK_ASSIGNED,
                    "Recurring task: " + instance.getTitle(), instance.getDescription(),
                    "TASK", instance.getId(), "/tasks/" + instance.getId());
            created++;
        }
        if (created > 0) {
            log.info("Spawned {} recurring task(s) for {}", created, asOf);
        }
        return created;
    }

    private void scheduleNextRecurrence(Task task) {
        if (!task.isRecurring() || task.getRecurrenceRule() == null) {
            return;
        }
        task.setNextRunOn(nextRunDate(LocalDate.now(), task.getRecurrenceRule()));
    }

    /** Supports DAILY, WEEKLY, MONTHLY and CUSTOM:&lt;n&gt;d rules. */
    private LocalDate nextRunDate(LocalDate from, String rule) {
        if (rule == null || rule.isBlank()) {
            return from.plusDays(1);
        }
        String normalised = rule.trim().toUpperCase();
        if (normalised.startsWith("DAILY")) {
            return from.plusDays(1);
        }
        if (normalised.startsWith("WEEKLY")) {
            return from.plusWeeks(1);
        }
        if (normalised.startsWith("MONTHLY")) {
            return from.plusMonths(1);
        }
        if (normalised.startsWith("CUSTOM:")) {
            String days = normalised.substring("CUSTOM:".length()).replaceAll("[^0-9]", "");
            return from.plusDays(days.isEmpty() ? 1 : Long.parseLong(days));
        }
        return from.plusDays(1);
    }

    private void validateRecurrence(String rule) {
        if (rule == null || rule.isBlank()) {
            throw new BusinessRuleException("RECURRENCE_RULE_REQUIRED",
                    "Set a recurrence rule: DAILY, WEEKLY, MONTHLY or CUSTOM:<n>d");
        }
    }

    // ------------------------------------------------------------ helpers

    private void assertCanEdit(Task task) {
        if (!canAccessTask(task)) throw new com.agency.crm.common.exception.AccessDeniedDataScopeException();
    }

    private boolean canAccessTask(Task task) {
        Long caller = SecurityUtils.requireUserId();
        return caller.equals(task.getAssignedTo()) || caller.equals(task.getAssignedBy())
                || dataScopeResolver.canAccessOwner(task.getAssignedTo());
    }

    private void notifyAssignee(Task task) {
        if (task.getAssignedTo().equals(SecurityUtils.currentUserId())) {
            return;
        }
        notificationService.notify(task.getAssignedTo(), Notification.Type.TASK_ASSIGNED,
                "New task: " + task.getTitle(), task.getDescription(),
                "TASK", task.getId(), "/tasks/" + task.getId(),
                task.getPriority() == Task.Priority.URGENT
                        ? Notification.Severity.DANGER : Notification.Severity.INFO);
    }

    public Task requireTask(Long id) {
        return taskRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Task", id));
    }

    private TaskListItem toListItem(Task task) {
        return new TaskListItem(task.getId(), task.getTitle(), task.getAssignedTo(),
                userName(task.getAssignedTo()), task.getPriority().name(), task.getStatus().name(),
                task.getTaskType().name(), task.getDueAt(), task.isOverdue(), task.getRefType(),
                task.getRefId(), task.getCreatedAt());
    }

    private TaskResponse toResponse(Task task) {
        List<SubtaskItem> subtasks = taskRepository
                .findByParentTaskIdAndDeletedAtIsNull(task.getId()).stream()
                .map(child -> new SubtaskItem(child.getId(), child.getTitle(),
                        child.getStatus().name(), child.getDueAt()))
                .toList();

        return new TaskResponse(task.getId(), task.getTitle(), task.getDescription(),
                task.getAssignedTo(), userName(task.getAssignedTo()), task.getAssignedBy(),
                userName(task.getAssignedBy()), task.getPriority().name(), task.getStatus().name(),
                task.getTaskType().name(), task.getDueAt(), task.isOverdue(), task.getStartedAt(),
                task.getCompletedAt(), task.getCompletionNote(), task.getParentTaskId(),
                task.getRefType(), task.getRefId(), task.isRecurring(), task.getRecurrenceRule(),
                task.getNextRunOn(), task.getReminderMinutesBefore(),
                (int) commentRepository.countByTaskIdAndDeletedAtIsNull(task.getId()),
                attachmentRepository.findByTaskIdAndDeletedAtIsNull(task.getId()).size(),
                subtasks, task.getCreatedAt());
    }

    private CommentResponse toCommentResponse(TaskComment comment) {
        return new CommentResponse(comment.getId(), comment.getComment(),
                readLongs(comment.getMentions()), comment.getCreatedBy(),
                userName(comment.getCreatedBy()), comment.getCreatedAt());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private Task.Status parseStatus(String raw) {
        try {
            return Task.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STATUS",
                    "Status must be PENDING, IN_PROGRESS, DONE or CANCELLED");
        }
    }

    private Task.Priority parsePriority(String raw) {
        if (raw == null || raw.isBlank()) {
            return Task.Priority.MEDIUM;
        }
        try {
            return Task.Priority.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Task.Priority.MEDIUM;
        }
    }

    private Task.TaskType parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            return Task.TaskType.GENERAL;
        }
        try {
            return Task.TaskType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            return Task.TaskType.GENERAL;
        }
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private List<Long> readLongs(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
