package com.agency.crm.communication.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.Map;

public final class CommunicationDtos {

    private CommunicationDtos() {
    }

    public record TemplateRequest(
            @NotBlank @Size(max = 120) String name,
            @NotBlank String category,
            String channel,
            @Size(max = 200) String subject,
            @NotBlank String body,
            List<String> variables,
            @Size(max = 20) String language,
            boolean active
    ) {
    }

    public record TemplateResponse(
            Long id, String name, String category, String channel, String subject, String body,
            List<String> variables, String language, boolean active, int usageCount
    ) {
    }

    /**
     * A template filled with real values, plus the {@code wa.me} link the agent
     * can open. V1 sends nothing from the server.
     */
    public record RenderedMessage(
            Long templateId, String subject, String body, String whatsappLink,
            List<String> missingVariables
    ) {
    }

    public record RenderRequest(
            String recipientType,
            Long recipientId,
            Map<String, String> variables
    ) {
    }

    public record LogMessageRequest(
            Long templateId,
            String channel,
            @NotBlank String recipientType,
            Long recipientId,
            @Size(max = 150) String recipientName,
            @Size(max = 20) String recipientPhone,
            @Size(max = 150) String recipientEmail,
            @Size(max = 200) String subject,
            @NotBlank String body,
            String refType,
            Long refId,
            @Size(max = 200) String deliveryNote
    ) {
    }

    public record MessageLogResponse(
            Long id, Long templateId, String templateName, String channel, String recipientType,
            Long recipientId, String recipientName, String recipientPhone, String subject,
            String body, String refType, Long refId, Long sentBy, String sentByName,
            Instant sentAt, String deliveryNote
    ) {
    }

    public record NotificationResponse(
            Long id, String type, String title, String body, String severity, String refType,
            Long refId, String actionUrl, boolean read, Instant readAt, Instant createdAt
    ) {
    }

    public record MarkReadRequest(List<Long> ids) {
    }
}
