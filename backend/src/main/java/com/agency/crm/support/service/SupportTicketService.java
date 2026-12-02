package com.agency.crm.support.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.delivery.entity.Shipment;
import com.agency.crm.delivery.repository.ShipmentRepository;
import com.agency.crm.order.entity.Order;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.patient.service.PatientService;
import com.agency.crm.support.dto.TicketDtos.*;
import com.agency.crm.support.entity.SupportTicket;
import com.agency.crm.support.entity.SupportTicket.Status;
import com.agency.crm.support.entity.TicketComment;
import com.agency.crm.support.repository.SupportTicketRepository;
import com.agency.crm.support.repository.TicketCommentRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.DocumentNumberService;
import com.agency.crm.system.service.SettingsService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SupportTicketService {
    private static final Map<Status, Set<Status>> TRANSITIONS = Map.of(
            Status.OPEN, Set.of(Status.IN_PROGRESS, Status.WAITING_CUSTOMER, Status.RESOLVED),
            Status.IN_PROGRESS, Set.of(Status.WAITING_CUSTOMER, Status.RESOLVED),
            Status.WAITING_CUSTOMER, Set.of(Status.IN_PROGRESS, Status.RESOLVED),
            Status.ESCALATED, Set.of(Status.IN_PROGRESS, Status.WAITING_CUSTOMER, Status.RESOLVED),
            Status.RESOLVED, Set.of(Status.CLOSED, Status.REOPENED),
            Status.CLOSED, Set.of(Status.REOPENED),
            Status.REOPENED, Set.of(Status.IN_PROGRESS, Status.WAITING_CUSTOMER, Status.RESOLVED));

    private final SupportTicketRepository tickets;
    private final TicketCommentRepository comments;
    private final ShipmentRepository shipments;
    private final OrderRepository orders;
    private final PatientService patients;
    private final UserRepository users;
    private final DataScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final SettingsService settings;
    private final NotificationService notifications;
    private final AuditService audit;

    public Page<TicketResponse> list(Status status, Pageable page) {
        Specification<SupportTicket> filters = (root, query, cb) -> cb.isNull(root.get("deletedAt"));
        if (status != null) {
            filters = filters.and((root, query, cb) -> cb.equal(root.get("status"), status));
        }
        var visible = scopes.visibleUserIds();
        if (visible.isPresent()) {
            var owners = visible.get();
            filters = filters.and((root, query, cb) -> cb.or(root.get("assignedTo").in(owners),
                    root.get("raisedBy").in(owners), root.get("escalatedTo").in(owners)));
        }
        return tickets.findAll(filters, page).map(TicketResponse::from);
    }

    public TicketResponse get(Long id) {
        return TicketResponse.from(requireVisible(id));
    }

    @Transactional
    public TicketResponse create(CreateTicket request) {
        Long orderId = request.orderId();
        if (request.shipmentId() != null) {
            Shipment shipment = shipments.findByIdAndDeletedAtIsNull(request.shipmentId())
                    .orElseThrow(() -> new NotFoundException("Shipment", request.shipmentId()));
            if (orderId != null && !orderId.equals(shipment.getOrderId())) {
                throw new BusinessRuleException("TICKET_LINK_MISMATCH", "Shipment belongs to a different order");
            }
            orderId = shipment.getOrderId();
        }

        Long patientId = request.patientId();
        if (orderId != null) {
            Long linkedOrderId = orderId;
            Order order = orders.findByIdAndDeletedAtIsNull(linkedOrderId)
                    .orElseThrow(() -> new NotFoundException("Order", linkedOrderId));
            if (patientId != null && !patientId.equals(order.getPatientId())) {
                throw new BusinessRuleException("TICKET_LINK_MISMATCH", "Order belongs to a different patient");
            }
            patientId = order.getPatientId();
        }
        if (patientId != null) {
            scopes.assertCanAccessOwner(patients.getEntity(patientId).getAssignedTo());
        }

        SupportTicket ticket = new SupportTicket();
        ticket.setTicketNo(numbers.next("TICKET", "TKT"));
        ticket.setSubject(request.subject().strip());
        ticket.setDescription(request.description().strip());
        ticket.setCategory(request.category());
        if (request.priority() != null) {
            ticket.setPriority(request.priority());
        }
        if (request.channel() != null) {
            ticket.setRaisedChannel(request.channel());
        }
        ticket.setPatientId(patientId);
        ticket.setOrderId(orderId);
        ticket.setShipmentId(request.shipmentId());
        ticket.setRaisedBy(SecurityUtils.requireUserId());
        ticket.setTeamId(SecurityUtils.requireUser().getTeamId());
        ticket.setSlaHours(Math.max(1, settings.getInt("support.sla_hours", 24)));
        ticket.setSlaDueAt(Instant.now().plus(ticket.getSlaHours(), ChronoUnit.HOURS));
        tickets.save(ticket);
        audit.record("SupportTicket", ticket.getId(), AuditLog.Action.CREATE, "Created support ticket");
        return TicketResponse.from(ticket);
    }

    @Transactional
    public TicketResponse assign(Long id, Long userId, boolean escalate) {
        SupportTicket ticket = requireVisible(id);
        if (!ticket.isOpen()) {
            throw new BusinessRuleException("TICKET_CLOSED", "Reopen the ticket before reassigning it");
        }
        User assignee = users.findByIdAndDeletedAtIsNull(userId).filter(User::canLogIn)
                .orElseThrow(() -> new NotFoundException("Active user", userId));
        scopes.assertCanAccessOwner(userId);
        if (escalate) {
            ticket.setEscalatedTo(userId);
            ticket.setEscalatedAt(Instant.now());
            ticket.setStatus(Status.ESCALATED);
        } else {
            ticket.setAssignedTo(userId);
            ticket.setTeamId(assignee.getTeamId());
        }
        audit.record("SupportTicket", id, AuditLog.Action.UPDATE, escalate ? "Escalated ticket" : "Assigned ticket");
        return TicketResponse.from(ticket);
    }

    @Transactional
    public TicketResponse changeStatus(Long id, StatusChange request) {
        SupportTicket ticket = requireVisible(id);
        Status next = request.status();
        if (next == ticket.getStatus()) {
            return TicketResponse.from(ticket);
        }
        if (!TRANSITIONS.get(ticket.getStatus()).contains(next)) {
            throw new BusinessRuleException("INVALID_TICKET_STATUS", "This ticket status change is not allowed");
        }
        Instant now = Instant.now();
        if (next == Status.RESOLVED) {
            if (request.resolution() == null || request.resolution().isBlank()) {
                throw new BusinessRuleException("RESOLUTION_REQUIRED", "Enter a resolution before resolving the ticket");
            }
            markBreach(ticket, now);
            ticket.setResolution(request.resolution().strip());
            ticket.setResolvedAt(now);
        } else if (next == Status.CLOSED) {
            ticket.setClosedAt(now);
            ticket.setSatisfactionRating(request.satisfactionRating());
        } else if (next == Status.REOPENED) {
            ticket.setResolvedAt(null);
            ticket.setClosedAt(null);
            ticket.setSatisfactionRating(null);
        }
        ticket.setStatus(next);
        audit.record("SupportTicket", id, AuditLog.Action.STATUS_CHANGE, "Ticket moved to " + next);
        return TicketResponse.from(ticket);
    }

    public Page<CommentResponse> comments(Long id, Pageable page) {
        requireVisible(id);
        return comments.findByTicketIdAndDeletedAtIsNullOrderByCreatedAtAscIdAsc(id, page)
                .map(CommentResponse::from);
    }

    @Transactional
    public CommentResponse comment(Long id, CommentRequest request) {
        SupportTicket ticket = requireVisible(id);
        if (ticket.getStatus() == Status.CLOSED) {
            throw new BusinessRuleException("TICKET_CLOSED", "Reopen the ticket before adding a comment");
        }
        TicketComment entry = new TicketComment();
        entry.setTicketId(id);
        entry.setInternal(request.internal());
        entry.setComment(request.comment().strip());
        if (!request.internal() && ticket.getFirstResponseAt() == null
                && !Objects.equals(ticket.getRaisedBy(), SecurityUtils.requireUserId())) {
            ticket.setFirstResponseAt(Instant.now());
        }
        return CommentResponse.from(comments.save(entry));
    }

    @Transactional
    public int checkSla() {
        Instant now = Instant.now();
        var due = tickets.findBySlaDueAtLessThanEqualAndSlaBreachedFalseAndStatusNotInAndDeletedAtIsNull(
                now, List.of(Status.RESOLVED, Status.CLOSED));
        due.forEach(ticket -> markBreach(ticket, now));
        return due.size();
    }

    private void markBreach(SupportTicket ticket, Instant now) {
        if (ticket.isSlaBreached() || ticket.getSlaDueAt() == null || now.isBefore(ticket.getSlaDueAt())) {
            return;
        }
        ticket.setSlaBreached(true);
        Long recipient = ticket.getEscalatedTo() != null ? ticket.getEscalatedTo()
                : ticket.getAssignedTo() != null ? ticket.getAssignedTo() : ticket.getRaisedBy();
        if (recipient != null) {
            notifications.notify(recipient, Notification.Type.TICKET_SLA, "Ticket SLA breached",
                    "Ticket " + ticket.getTicketNo() + " passed its resolution deadline.",
                    "TICKET", ticket.getId(), "/support/tickets/" + ticket.getId());
        }
    }

    private SupportTicket requireVisible(Long id) {
        SupportTicket ticket = tickets.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Support ticket", id));
        var visible = scopes.visibleUserIds();
        if (visible.isPresent()) {
            var owners = visible.get();
            if (!owners.stream().anyMatch(owner -> owner.equals(ticket.getRaisedBy())
                    || owner.equals(ticket.getAssignedTo()) || owner.equals(ticket.getEscalatedTo()))) {
                throw new AccessDeniedDataScopeException();
            }
        }
        return ticket;
    }
}
