package com.agency.crm.sales.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.sales.dto.SalesDtos.CheckInRequest;
import com.agency.crm.sales.dto.SalesDtos.CheckOutRequest;
import com.agency.crm.sales.dto.SalesDtos.LeaderboardEntry;
import com.agency.crm.sales.dto.SalesDtos.MeetingRequest;
import com.agency.crm.sales.dto.SalesDtos.MeetingResponse;
import com.agency.crm.sales.dto.SalesDtos.PlanVisitRequest;
import com.agency.crm.sales.dto.SalesDtos.TargetRequest;
import com.agency.crm.sales.dto.SalesDtos.TargetResponse;
import com.agency.crm.sales.dto.SalesDtos.VisitResponse;
import com.agency.crm.sales.service.VisitMeetingTargetService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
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
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Field visits, meetings & targets", description = "Field sales activity and targets")
public class SalesActivityController {

    private final VisitMeetingTargetService service;

    // --------------------------------------------------------------- visits

    @GetMapping("/visits")
    @PreAuthorize("hasAuthority('VISIT_VIEW')")
    public PageResponse<VisitResponse> visits(@RequestParam(required = false) String status,
                                              @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(service.visits(status, pageable));
    }

    @GetMapping("/visits/current")
    @PreAuthorize("hasAuthority('VISIT_VIEW')")
    @Operation(summary = "The visit I am currently checked in to")
    public ResponseEntity<VisitResponse> current() {
        return service.currentVisit().map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/visits")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('VISIT_CREATE')")
    public VisitResponse plan(@Valid @RequestBody PlanVisitRequest request) {
        return service.plan(request);
    }

    @PostMapping("/visits/check-in")
    @PreAuthorize("hasAuthority('VISIT_CREATE')")
    @Operation(summary = "Check in to a visit with a one-time location capture")
    public VisitResponse checkIn(@Valid @RequestBody CheckInRequest request) {
        return service.checkIn(request);
    }

    @PostMapping("/visits/{id}/check-out")
    @PreAuthorize("hasAuthority('VISIT_CREATE')")
    public VisitResponse checkOut(@PathVariable Long id, @Valid @RequestBody CheckOutRequest request) {
        return service.checkOut(id, request);
    }

    @DeleteMapping("/visits/{id}")
    @PreAuthorize("hasAuthority('VISIT_EDIT')")
    public ActionResponse cancelVisit(@PathVariable Long id) {
        service.cancelVisit(id);
        return ActionResponse.ok("Visit cancelled");
    }

    // ------------------------------------------------------------- meetings

    @GetMapping("/meetings")
    @PreAuthorize("hasAuthority('MEETING_VIEW')")
    @Operation(summary = "Meetings calendar for a date range (month, week or day)")
    public List<MeetingResponse> calendar(@RequestParam Instant from, @RequestParam Instant to) {
        return service.calendar(from, to);
    }

    @PostMapping("/meetings")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('MEETING_CREATE')")
    public MeetingResponse createMeeting(@Valid @RequestBody MeetingRequest request) {
        return service.createMeeting(request);
    }

    @PutMapping("/meetings/{id}")
    @PreAuthorize("hasAuthority('MEETING_EDIT')")
    public MeetingResponse updateMeeting(@PathVariable Long id, @Valid @RequestBody MeetingRequest request) {
        return service.updateMeeting(id, request);
    }

    @PatchMapping("/meetings/{id}/complete")
    @PreAuthorize("hasAuthority('MEETING_EDIT')")
    public MeetingResponse completeMeeting(@PathVariable Long id,
                                           @RequestBody(required = false) Map<String, String> body) {
        return service.completeMeeting(id, body == null ? null : body.get("minutes"));
    }

    @PatchMapping("/meetings/{id}/cancel")
    @PreAuthorize("hasAuthority('MEETING_EDIT')")
    public MeetingResponse cancelMeeting(@PathVariable Long id) {
        return service.cancelMeeting(id);
    }

    // -------------------------------------------------------------- targets

    @GetMapping("/targets")
    @PreAuthorize("hasAuthority('TARGET_VIEW')")
    public List<TargetResponse> targets(@RequestParam(required = false) LocalDate from,
                                        @RequestParam(required = false) LocalDate to) {
        return service.targets(from, to);
    }

    @GetMapping("/targets/leaderboard")
    @PreAuthorize("hasAuthority('TARGET_VIEW')")
    @Operation(summary = "Ranked achievement against target for one metric")
    public List<LeaderboardEntry> leaderboard(@RequestParam(defaultValue = "REVENUE") String metric,
                                              @RequestParam(required = false) LocalDate from,
                                              @RequestParam(required = false) LocalDate to) {
        return service.leaderboard(metric, from, to);
    }

    @PostMapping("/targets")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TARGET_CREATE')")
    public TargetResponse createTarget(@Valid @RequestBody TargetRequest request) {
        return service.saveTarget(null, request);
    }

    @PutMapping("/targets/{id}")
    @PreAuthorize("hasAuthority('TARGET_EDIT')")
    public TargetResponse updateTarget(@PathVariable Long id, @Valid @RequestBody TargetRequest request) {
        return service.saveTarget(id, request);
    }

    @DeleteMapping("/targets/{id}")
    @PreAuthorize("hasAuthority('TARGET_DELETE')")
    public ActionResponse deleteTarget(@PathVariable Long id) {
        service.deleteTarget(id);
        return ActionResponse.ok("Target deleted");
    }
}
