package com.agency.crm.telecaller.web;

import com.agency.crm.common.web.ActionResponse;
import com.agency.crm.common.web.PageResponse;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignAgentProgress;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignLeadSelection;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignResponse;
import com.agency.crm.telecaller.entity.CampaignLead;
import com.agency.crm.telecaller.service.CampaignService;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/campaigns")
@RequiredArgsConstructor
@Tag(name = "Call campaigns", description = "Lead batches assigned to telecallers (no auto-dialler)")
public class CampaignController {

    private final CampaignService campaignService;

    @GetMapping
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    public PageResponse<CampaignResponse> list(@PageableDefault(size = 20) Pageable pageable) {
        return PageResponse.of(campaignService.list(pageable));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    public CampaignResponse get(@PathVariable Long id) {
        return campaignService.refreshCounters(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CAMPAIGN_CREATE')")
    public CampaignResponse create(@Valid @RequestBody CampaignRequest request) {
        return campaignService.create(request);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    public CampaignResponse update(@PathVariable Long id, @Valid @RequestBody CampaignRequest request) {
        return campaignService.update(id, request);
    }

    @PostMapping("/{id}/leads")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    @Operation(summary = "Add leads by id or by filter and spread them across the chosen agents")
    public CampaignResponse addLeads(@PathVariable Long id,
                                     @Valid @RequestBody CampaignLeadSelection selection) {
        return campaignService.addLeads(id, selection);
    }

    @GetMapping("/{id}/leads")
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    public PageResponse<CampaignLeadItem> leads(@PathVariable Long id,
                                                @PageableDefault(size = 25) Pageable pageable) {
        return PageResponse.of(campaignService.leads(id, pageable), CampaignLeadItem::from);
    }

    @GetMapping("/{id}/progress")
    @PreAuthorize("hasAuthority('CAMPAIGN_VIEW')")
    @Operation(summary = "Per-agent progress: assigned, called and connected")
    public List<CampaignAgentProgress> progress(@PathVariable Long id) {
        return campaignService.agentProgress(id);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('CAMPAIGN_EDIT')")
    public CampaignResponse changeStatus(@PathVariable Long id, @RequestBody Map<String, String> body) {
        return campaignService.changeStatus(id, body.get("status"));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('CAMPAIGN_DELETE')")
    public ActionResponse delete(@PathVariable Long id) {
        campaignService.delete(id);
        return ActionResponse.ok("Campaign deleted");
    }

    public record CampaignLeadItem(Long id, Long leadId, Long assignedTo, String status,
                                   int attempts, java.time.Instant lastAttemptAt) {
        static CampaignLeadItem from(CampaignLead row) {
            return new CampaignLeadItem(row.getId(), row.getLeadId(), row.getAssignedTo(),
                    row.getStatus().name(), row.getAttempts(), row.getLastAttemptAt());
        }
    }
}
