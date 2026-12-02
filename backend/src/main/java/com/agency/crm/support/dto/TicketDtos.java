package com.agency.crm.support.dto;

import com.agency.crm.support.entity.SupportTicket;
import com.agency.crm.support.entity.TicketComment;
import jakarta.validation.constraints.*;

import java.time.Instant;

public final class TicketDtos {
    private TicketDtos() {}

    public record CreateTicket(@NotBlank @Size(max = 250) String subject,
                               @NotBlank @Size(max = 8000) String description,
                               @NotNull SupportTicket.Category category, SupportTicket.Priority priority,
                               SupportTicket.Channel channel, @Positive Long patientId, @Positive Long orderId,
                               @Positive Long shipmentId) {}

    public record Assignment(@NotNull @Positive Long userId) {}

    public record StatusChange(@NotNull SupportTicket.Status status,
                               @Size(max = 8000) String resolution,
                               @Min(1) @Max(5) Integer satisfactionRating) {}

    public record CommentRequest(@NotBlank @Size(max = 8000) String comment, boolean internal) {}

    public record TicketResponse(Long id, String ticketNo, String subject, String description,
                                 SupportTicket.Category category, SupportTicket.Priority priority,
                                 SupportTicket.Channel channel, SupportTicket.Status status,
                                 Long patientId, Long orderId, Long shipmentId, Long raisedBy, Long assignedTo,
                                 Long teamId, int slaHours, Instant slaDueAt, boolean slaBreached,
                                 Instant firstResponseAt, Instant resolvedAt, Instant closedAt, String resolution,
                                 Integer satisfactionRating, Long escalatedTo, Instant escalatedAt, Instant createdAt) {
        public static TicketResponse from(SupportTicket ticket) {
            return new TicketResponse(ticket.getId(), ticket.getTicketNo(), ticket.getSubject(),
                    ticket.getDescription(), ticket.getCategory(), ticket.getPriority(), ticket.getRaisedChannel(),
                    ticket.getStatus(), ticket.getPatientId(), ticket.getOrderId(), ticket.getShipmentId(),
                    ticket.getRaisedBy(), ticket.getAssignedTo(), ticket.getTeamId(), ticket.getSlaHours(),
                    ticket.getSlaDueAt(), ticket.isSlaBreached(), ticket.getFirstResponseAt(), ticket.getResolvedAt(),
                    ticket.getClosedAt(), ticket.getResolution(), ticket.getSatisfactionRating(),
                    ticket.getEscalatedTo(), ticket.getEscalatedAt(), ticket.getCreatedAt());
        }
    }

    public record CommentResponse(Long id, String comment, boolean internal, Long authorId, Instant createdAt) {
        public static CommentResponse from(TicketComment entry) {
            return new CommentResponse(entry.getId(), entry.getComment(), entry.isInternal(), entry.getCreatedBy(),
                    entry.getCreatedAt());
        }
    }
}
