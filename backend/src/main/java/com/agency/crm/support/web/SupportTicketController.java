package com.agency.crm.support.web;

import com.agency.crm.common.web.PageResponse;
import com.agency.crm.support.dto.TicketDtos.*;
import com.agency.crm.support.entity.SupportTicket.Status;
import com.agency.crm.support.service.SupportTicketService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/support/tickets")
@RequiredArgsConstructor
public class SupportTicketController {
    private final SupportTicketService tickets;

    @GetMapping
    @PreAuthorize("hasAuthority('TICKET_VIEW')")
    public PageResponse<TicketResponse> list(@RequestParam(required = false) Status status,
                                             @PageableDefault(size = 25, sort = "id") Pageable page) {
        return PageResponse.of(tickets.list(status, page));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('TICKET_VIEW')")
    public TicketResponse get(@PathVariable Long id) {
        return tickets.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TICKET_CREATE')")
    public TicketResponse create(@Valid @RequestBody CreateTicket request) {
        return tickets.create(request);
    }

    @PatchMapping("/{id}/assignment")
    @PreAuthorize("hasAuthority('TICKET_ASSIGN')")
    public TicketResponse assign(@PathVariable Long id, @Valid @RequestBody Assignment request) {
        return tickets.assign(id, request.userId(), false);
    }

    @PatchMapping("/{id}/escalation")
    @PreAuthorize("hasAuthority('TICKET_ESCALATE')")
    public TicketResponse escalate(@PathVariable Long id, @Valid @RequestBody Assignment request) {
        return tickets.assign(id, request.userId(), true);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('TICKET_EDIT')")
    public TicketResponse status(@PathVariable Long id, @Valid @RequestBody StatusChange request) {
        return tickets.changeStatus(id, request);
    }

    @GetMapping("/{id}/comments")
    @PreAuthorize("hasAuthority('TICKET_VIEW')")
    public PageResponse<CommentResponse> comments(@PathVariable Long id, @PageableDefault Pageable page) {
        return PageResponse.of(tickets.comments(id, page));
    }

    @PostMapping("/{id}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyAuthority('TICKET_CREATE', 'TICKET_EDIT')")
    public CommentResponse comment(@PathVariable Long id, @Valid @RequestBody CommentRequest request) {
        return tickets.comment(id, request);
    }
}
