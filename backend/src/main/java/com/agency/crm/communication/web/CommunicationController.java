package com.agency.crm.communication.web;

import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.communication.dto.CommunicationDtos.LogMessageRequest;
import com.agency.crm.communication.dto.CommunicationDtos.MarkReadRequest;
import com.agency.crm.communication.dto.CommunicationDtos.MessageLogResponse;
import com.agency.crm.communication.dto.CommunicationDtos.NotificationResponse;
import com.agency.crm.communication.dto.CommunicationDtos.RenderRequest;
import com.agency.crm.communication.dto.CommunicationDtos.RenderedMessage;
import com.agency.crm.communication.dto.CommunicationDtos.TemplateRequest;
import com.agency.crm.communication.dto.CommunicationDtos.TemplateResponse;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.communication.repository.NotificationRepository;
import com.agency.crm.communication.service.MessagingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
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

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Communication", description = "Templates, manual message log and notifications")
public class CommunicationController {

    private final MessagingService messagingService;
    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;

    // ----------------------------------------------------------- templates

    @GetMapping("/templates")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    public List<TemplateResponse> templates(@RequestParam(defaultValue = "false") boolean activeOnly) {
        return messagingService.templates(activeOnly);
    }

    @GetMapping("/templates/{id}")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    public TemplateResponse template(@PathVariable Long id) {
        return messagingService.template(id);
    }

    @PostMapping("/templates")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEMPLATE_CREATE')")
    public TemplateResponse createTemplate(@Valid @RequestBody TemplateRequest request) {
        return messagingService.createTemplate(request);
    }

    @PutMapping("/templates/{id}")
    @PreAuthorize("hasAuthority('TEMPLATE_EDIT')")
    public TemplateResponse updateTemplate(@PathVariable Long id,
                                           @Valid @RequestBody TemplateRequest request) {
        return messagingService.updateTemplate(id, request);
    }

    @DeleteMapping("/templates/{id}")
    @PreAuthorize("hasAuthority('TEMPLATE_DELETE')")
    public ActionResponse deleteTemplate(@PathVariable Long id) {
        messagingService.deleteTemplate(id);
        return ActionResponse.ok("Template deleted");
    }

    @PostMapping("/templates/{id}/render")
    @PreAuthorize("hasAuthority('TEMPLATE_VIEW')")
    @Operation(summary = "Fill a template for one recipient",
            description = "Returns the finished text plus a wa.me link. Nothing is sent from the "
                    + "server in V1: the agent sends it and then logs it.")
    public RenderedMessage render(@PathVariable Long id, @RequestBody(required = false) RenderRequest request) {
        return messagingService.render(id, request);
    }

    // --------------------------------------------------------- message log

    @PostMapping("/messages")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MESSAGE_CREATE')")
    @Operation(summary = "Record a message that was sent by hand")
    public MessageLogResponse logMessage(@Valid @RequestBody LogMessageRequest request) {
        return messagingService.logMessage(request);
    }

    @GetMapping("/messages")
    @PreAuthorize("hasAuthority('MESSAGE_VIEW')")
    public PageResponse<MessageLogResponse> messages(
            @RequestParam(required = false) String recipientType,
            @RequestParam(required = false) Long recipientId,
            @RequestParam(required = false) Long sentBy,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to,
            @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(messagingService.logs(recipientType, recipientId, sentBy,
                from, to, pageable));
    }

    @GetMapping("/messages/for")
    @PreAuthorize("hasAuthority('MESSAGE_VIEW')")
    @Operation(summary = "Message history for one lead, patient or employee")
    public List<MessageLogResponse> messagesFor(@RequestParam String recipientType,
                                                @RequestParam Long recipientId) {
        return messagingService.logsFor(recipientType, recipientId);
    }

    // ------------------------------------------------------- notifications

    @GetMapping("/notifications")
    @Operation(summary = "My notifications",
            description = "Tabs: all, unread or mentions. Delivered live over WebSocket too.")
    public PageResponse<NotificationResponse> notifications(
            @RequestParam(defaultValue = "all") String filter,
            @PageableDefault(size = 30) Pageable pageable) {
        Long userId = SecurityUtils.requireUserId();

        var page = switch (filter == null ? "all" : filter.toLowerCase()) {
            case "unread" -> notificationRepository
                    .findByUserIdAndReadFalseAndDeletedAtIsNullOrderByCreatedAtDesc(userId, pageable);
            case "mentions" -> notificationRepository
                    .findByUserIdAndTypeInAndDeletedAtIsNullOrderByCreatedAtDesc(userId,
                            List.of(Notification.Type.CHAT_MENTION, Notification.Type.TASK_COMMENT),
                            pageable);
            default -> notificationRepository
                    .findByUserIdAndDeletedAtIsNullOrderByCreatedAtDesc(userId, pageable);
        };
        return PageResponse.of(page, this::toNotificationResponse);
    }

    @GetMapping("/notifications/unread-count")
    @Operation(summary = "Unread count for the bell badge")
    public ActionResponse unreadCount() {
        return ActionResponse.ok(String.valueOf(
                notificationService.unreadCount(SecurityUtils.requireUserId())));
    }

    @PatchMapping("/notifications/read")
    @Operation(summary = "Mark specific notifications read")
    public ActionResponse markRead(@RequestBody MarkReadRequest request) {
        notificationService.markRead(SecurityUtils.requireUserId(), request.ids());
        return ActionResponse.ok("Marked read");
    }

    @PatchMapping("/notifications/read-all")
    public ActionResponse markAllRead() {
        int count = notificationService.markAllRead(SecurityUtils.requireUserId());
        return ActionResponse.ok(count + " notification(s) marked read");
    }

    private NotificationResponse toNotificationResponse(Notification notification) {
        return new NotificationResponse(notification.getId(), notification.getType().name(),
                notification.getTitle(), notification.getBody(), notification.getSeverity().name(),
                notification.getRefType(), notification.getRefId(), notification.getActionUrl(),
                notification.isRead(), notification.getReadAt(), notification.getCreatedAt());
    }
}
