package com.agency.crm.refill.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.refill.dto.RefillDtos.AdherenceRequest;
import com.agency.crm.refill.dto.RefillDtos.AdherenceResponse;
import com.agency.crm.refill.dto.RefillDtos.CampaignRequest;
import com.agency.crm.refill.dto.RefillDtos.CampaignResponse;
import com.agency.crm.refill.dto.RefillDtos.CampaignStatusRequest;
import com.agency.crm.refill.dto.RefillDtos.FromOrderRequest;
import com.agency.crm.refill.dto.RefillDtos.OutcomeRequest;
import com.agency.crm.refill.dto.RefillDtos.RefillDashboard;
import com.agency.crm.refill.dto.RefillDtos.RepeatOrderRequest;
import com.agency.crm.refill.dto.RefillDtos.RepeatOrderResponse;
import com.agency.crm.refill.dto.RefillDtos.ReminderResponse;
import com.agency.crm.refill.dto.RefillDtos.ScheduleRequest;
import com.agency.crm.refill.dto.RefillDtos.ScheduleResponse;
import com.agency.crm.refill.dto.RefillDtos.StopRequest;
import com.agency.crm.refill.entity.RefillSchedule;
import com.agency.crm.refill.entity.ReminderLog;
import com.agency.crm.refill.service.AdherenceService;
import com.agency.crm.refill.service.RefillService;
import com.agency.crm.refill.service.ReminderCampaignService;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
@Tag(name = "Refills", description = "Refill schedules, reminder follow-up, adherence and campaigns")
public class RefillController {

    private final RefillService refillService;
    private final AdherenceService adherenceService;
    private final ReminderCampaignService campaignService;

    // ------------------------------------------------------------ schedules

    @GetMapping("/refills")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    public PageResponse<ScheduleResponse> search(@RequestParam(required = false) RefillSchedule.Status status,
                                                 @RequestParam(required = false) Long assignedTo,
                                                 @RequestParam(required = false) Long patientId,
                                                 @RequestParam(required = false) LocalDate dueOnOrBefore,
                                                 @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(refillService.search(status, assignedTo, patientId, dueOnOrBefore, pageable));
    }

    @GetMapping("/refills/due")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    @Operation(summary = "Active schedules due within the next N days (default 7), most urgent first")
    public PageResponse<ScheduleResponse> due(@RequestParam(defaultValue = "7") int days,
                                              @RequestParam(required = false) Long assignedTo,
                                              @PageableDefault(size = 50) Pageable pageable) {
        return PageResponse.of(refillService.search(RefillSchedule.Status.ACTIVE, assignedTo, null,
                LocalDate.now().plusDays(Math.max(0, days)), pageable));
    }

    @GetMapping("/refills/dashboard")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    public RefillDashboard dashboard() {
        return refillService.dashboard();
    }

    @GetMapping("/refills/{id}")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    public ScheduleResponse get(@PathVariable Long id) {
        return refillService.get(id);
    }

    @PostMapping("/refills")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REFILL_CREATE')")
    public ScheduleResponse create(@Valid @RequestBody ScheduleRequest request) {
        return refillService.create(request);
    }

    @PostMapping("/refills/from-order/{orderId}")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REFILL_CREATE')")
    @Operation(summary = "Start a refill schedule for every medicine on an order")
    public List<ScheduleResponse> fromOrder(@PathVariable Long orderId,
                                            @Valid @RequestBody(required = false) FromOrderRequest request) {
        return refillService.createFromOrder(orderId, request);
    }

    @PutMapping("/refills/{id}")
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public ScheduleResponse update(@PathVariable Long id, @Valid @RequestBody ScheduleRequest request) {
        return refillService.update(id, request);
    }

    @PatchMapping("/refills/{id}/pause")
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public ScheduleResponse pause(@PathVariable Long id) {
        return refillService.pause(id);
    }

    @PatchMapping("/refills/{id}/resume")
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public ScheduleResponse resume(@PathVariable Long id) {
        return refillService.resume(id);
    }

    @PatchMapping("/refills/{id}/stop")
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public ScheduleResponse stop(@PathVariable Long id, @Valid @RequestBody StopRequest request) {
        return refillService.stop(id, request.reason());
    }

    @DeleteMapping("/refills/{id}")
    @PreAuthorize("hasAuthority('REFILL_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        refillService.delete(id);
        return ActionResponse.ok("Refill schedule deleted");
    }

    @PostMapping("/refills/repeat-order")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REFILL_EDIT') and hasAuthority('ORDER_CREATE')")
    @Operation(summary = "One-click repeat order from the due refills of a patient",
            description = "Goes through the normal order path, so the Rx gate and stock rules still apply.")
    public RepeatOrderResponse repeatOrder(@Valid @RequestBody RepeatOrderRequest request) {
        return refillService.repeatOrder(request);
    }

    // ------------------------------------------------------------- reminders

    @GetMapping("/refills/reminders")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    @Operation(summary = "Reminder worklist (pending by default; telecallers see their own)")
    public PageResponse<ReminderResponse> reminders(@RequestParam(required = false) ReminderLog.Status status,
                                                    @RequestParam(required = false) Long assignedTo,
                                                    @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(refillService.reminders(status, assignedTo, pageable));
    }

    @PatchMapping("/refills/reminders/{id}/outcome")
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public ReminderResponse logOutcome(@PathVariable Long id, @Valid @RequestBody OutcomeRequest request) {
        return refillService.logOutcome(id, request);
    }

    @GetMapping("/patients/{patientId}/refills")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    public List<ScheduleResponse> forPatient(@PathVariable Long patientId) {
        return refillService.forPatient(patientId);
    }

    @GetMapping("/patients/{patientId}/reminders")
    @PreAuthorize("hasAuthority('REFILL_VIEW')")
    public List<ReminderResponse> remindersForPatient(@PathVariable Long patientId) {
        return refillService.remindersForPatient(patientId);
    }

    // ------------------------------------------------------------- adherence

    @GetMapping("/patients/{patientId}/adherence")
    @PreAuthorize("hasAuthority('PATIENT_HEALTH_VIEW')")
    public List<AdherenceResponse> adherence(@PathVariable Long patientId) {
        return adherenceService.history(patientId);
    }

    @PostMapping("/patients/{patientId}/adherence")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REFILL_EDIT')")
    public AdherenceResponse recordAdherence(@PathVariable Long patientId,
                                             @Valid @RequestBody AdherenceRequest request) {
        return adherenceService.record(patientId, request);
    }

    // ------------------------------------------------------------- campaigns

    @GetMapping("/refills/campaigns")
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    public List<CampaignResponse> campaigns() {
        return campaignService.list();
    }

    @GetMapping("/refills/campaigns/{id}")
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    public CampaignResponse campaign(@PathVariable Long id) {
        return campaignService.get(id);
    }

    @PostMapping("/refills/campaigns")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CAMPAIGN_CREATE')")
    public CampaignResponse createCampaign(@Valid @RequestBody CampaignRequest request) {
        return campaignService.create(request);
    }

    @PutMapping("/refills/campaigns/{id}")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    public CampaignResponse updateCampaign(@PathVariable Long id, @Valid @RequestBody CampaignRequest request) {
        return campaignService.update(id, request);
    }

    @PostMapping("/refills/campaigns/{id}/launch")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    @Operation(summary = "Build the target list and open a call task per target")
    public CampaignResponse launch(@PathVariable Long id) {
        return campaignService.launch(id);
    }

    @PatchMapping("/refills/campaigns/{id}/status")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    public CampaignResponse campaignStatus(@PathVariable Long id,
                                           @Valid @RequestBody CampaignStatusRequest request) {
        return campaignService.changeStatus(id, request.status());
    }
}
