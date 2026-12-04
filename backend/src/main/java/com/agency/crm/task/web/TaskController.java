package com.agency.crm.task.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.task.dto.TaskDtos.AttachmentResponse;
import com.agency.crm.task.dto.TaskDtos.CommentRequest;
import com.agency.crm.task.dto.TaskDtos.CommentResponse;
import com.agency.crm.task.dto.TaskDtos.TaskListItem;
import com.agency.crm.task.dto.TaskDtos.TaskRequest;
import com.agency.crm.task.dto.TaskDtos.TaskResponse;
import com.agency.crm.task.dto.TaskDtos.UpdateTaskStatusRequest;
import com.agency.crm.task.dto.TaskDtos.WorkloadItem;
import com.agency.crm.task.entity.Task;
import com.agency.crm.task.service.TaskService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/v1/tasks")
@RequiredArgsConstructor
@Tag(name = "Tasks", description = "Tasks, comments, attachments and recurrence")
public class TaskController {

    private final TaskService taskService;

    @GetMapping
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    @Operation(summary = "Task list or board, filtered and scoped to the caller")
    public PageResponse<TaskListItem> list(
            @RequestParam(required = false) String query,
            @RequestParam(required = false) Long assignedTo,
            @RequestParam(required = false) Task.Status status,
            @RequestParam(required = false) Task.Priority priority,
            @RequestParam(required = false) String refType,
            @RequestParam(required = false) Long refId,
            @RequestParam(required = false) Boolean overdueOnly,
            @PageableDefault(size = 25, sort = "dueAt", direction = Sort.Direction.ASC)
            Pageable pageable) {
        return PageResponse.of(taskService.search(query, assignedTo, status, priority,
                refType, refId, overdueOnly, pageable));
    }

    @GetMapping("/workload")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    @Operation(summary = "Open and overdue task counts per team member")
    public List<WorkloadItem> workload() {
        return taskService.workload();
    }

    @GetMapping("/for-entity")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    @Operation(summary = "Tasks linked to a lead, order, patient or asset")
    public List<TaskListItem> forEntity(@RequestParam String refType, @RequestParam Long refId) {
        return taskService.forEntity(refType, refId);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public TaskResponse get(@PathVariable Long id) {
        return taskService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TASK_CREATE')")
    public TaskResponse create(@Valid @RequestBody TaskRequest request) {
        return taskService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_EDIT')")
    public TaskResponse update(@PathVariable Long id, @Valid @RequestBody TaskRequest request) {
        return taskService.update(id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('TASK_EDIT')")
    @Operation(summary = "Move a task to Pending, In progress, Done or Cancelled")
    public TaskResponse updateStatus(@PathVariable Long id,
                                     @Valid @RequestBody UpdateTaskStatusRequest request) {
        return taskService.updateStatus(id, request);
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public ActionResponse delete(@PathVariable Long id) {
        taskService.delete(id);
        return ActionResponse.ok("Task deleted");
    }

    // ------------------------------------------------------------ comments

    @GetMapping("/{id}/comments")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public List<CommentResponse> comments(@PathVariable Long id) {
        return taskService.comments(id);
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    @Operation(summary = "Comment on a task; @mentioned users are notified")
    public CommentResponse addComment(@PathVariable Long id,
                                      @Valid @RequestBody CommentRequest request) {
        return taskService.addComment(id, request);
    }

    // --------------------------------------------------------- attachments

    @GetMapping("/{id}/attachments")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public List<AttachmentResponse> attachments(@PathVariable Long id) {
        return taskService.attachments(id);
    }

    @GetMapping("/{id}/activity")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public PageResponse<TaskService.TaskActivity> activity(@PathVariable Long id,
            @PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(taskService.activity(id, pageable));
    }

    @GetMapping("/{id}/attachments/{attachmentId}/download")
    @PreAuthorize("hasAuthority('TASK_VIEW')")
    public org.springframework.http.ResponseEntity<org.springframework.core.io.InputStreamResource> downloadAttachment(
            @PathVariable Long id, @PathVariable Long attachmentId) {
        return com.agency.crm.system.web.PrivateFileResponse.download(taskService.downloadAttachment(id, attachmentId));
    }

    @PostMapping(path = "/{id}/attachments", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TASK_EDIT')")
    public AttachmentResponse addAttachment(@PathVariable Long id,
                                            @RequestParam("file") MultipartFile file,
                                            @RequestParam(required = false) String caption) {
        return taskService.addAttachment(id, file, caption);
    }

    @DeleteMapping("/attachments/{attachmentId}")
    @PreAuthorize("hasAuthority('TASK_EDIT')")
    public ActionResponse deleteAttachment(@PathVariable Long attachmentId) {
        taskService.deleteAttachment(attachmentId);
        return ActionResponse.ok("Attachment deleted");
    }
}
