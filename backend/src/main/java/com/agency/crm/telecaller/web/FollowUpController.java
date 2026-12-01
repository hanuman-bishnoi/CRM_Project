package com.agency.crm.telecaller.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.CompleteFollowUpRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.FollowUpRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.FollowUpResponse;
import com.agency.crm.telecaller.service.FollowUpService;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/follow-ups")
@RequiredArgsConstructor
@Tag(name = "Follow-ups", description = "Follow-up and callback scheduling with reminders")
public class FollowUpController {

    private final FollowUpService followUpService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FOLLOW_UP_CREATE')")
    @Operation(summary = "Schedule a follow-up or callback")
    public FollowUpResponse create(@Valid @RequestBody FollowUpRequest request) {
        return followUpService.create(request);
    }

    @GetMapping("/overdue")
    @PreAuthorize("hasAuthority('FOLLOW_UP_VIEW')")
    public PageResponse<FollowUpResponse> overdue(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(followUpService.overdue(pageable));
    }

    @GetMapping("/today")
    @PreAuthorize("hasAuthority('FOLLOW_UP_VIEW')")
    public PageResponse<FollowUpResponse> today(@PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(followUpService.today(pageable));
    }

    @GetMapping("/upcoming")
    @PreAuthorize("hasAuthority('FOLLOW_UP_VIEW')")
    public PageResponse<FollowUpResponse> upcoming(@RequestParam(defaultValue = "7") int days,
                                                   @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(followUpService.upcoming(days, pageable));
    }

    @GetMapping("/by-lead/{leadId}")
    @PreAuthorize("hasAuthority('FOLLOW_UP_VIEW')")
    public List<FollowUpResponse> byLead(@PathVariable Long leadId) {
        return followUpService.forLead(leadId);
    }

    @PatchMapping("/{id}/complete")
    @PreAuthorize("hasAuthority('FOLLOW_UP_EDIT')")
    @Operation(summary = "Mark a follow-up done, optionally scheduling the next one")
    public FollowUpResponse complete(@PathVariable Long id,
                                     @Valid @RequestBody CompleteFollowUpRequest request) {
        return followUpService.complete(id, request);
    }

    @PatchMapping("/{id}/reschedule")
    @PreAuthorize("hasAuthority('FOLLOW_UP_EDIT')")
    public FollowUpResponse reschedule(@PathVariable Long id, @RequestBody Map<String, String> body) {
        Instant newTime = Instant.parse(body.get("scheduledAt"));
        return followUpService.reschedule(id, newTime, body.get("purpose"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('FOLLOW_UP_EDIT')")
    public ActionResponse cancel(@PathVariable Long id,
                                 @RequestParam(required = false) String reason) {
        followUpService.cancel(id, reason);
        return ActionResponse.ok("Follow-up cancelled");
    }
}
