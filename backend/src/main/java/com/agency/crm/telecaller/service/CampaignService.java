package com.agency.crm.telecaller.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.lead.dto.LeadDtos.LeadListItem;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignAgentProgress;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignLeadSelection;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.CampaignResponse;
import com.agency.crm.telecaller.entity.CallCampaign;
import com.agency.crm.telecaller.entity.CallScript;
import com.agency.crm.telecaller.entity.CampaignLead;
import com.agency.crm.telecaller.repository.CallCampaignRepository;
import com.agency.crm.telecaller.repository.CallScriptRepository;
import com.agency.crm.telecaller.repository.CampaignLeadRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * Call campaigns: a batch of leads assigned to telecallers (blueprint module 4).
 * No auto-dialling in V1, so a campaign is a work queue, not a dialer.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CampaignService {

    private static final int MAX_CAMPAIGN_LEADS = 5_000;

    private final CallCampaignRepository campaignRepository;
    private final CampaignLeadRepository campaignLeadRepository;
    private final CallScriptRepository scriptRepository;
    private final UserRepository userRepository;
    private final LeadService leadService;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    public Page<CampaignResponse> list(Pageable pageable) {
        return campaignRepository.findByDeletedAtIsNullOrderByCreatedAtDesc(pageable)
                .map(this::toResponse);
    }

    public CampaignResponse get(Long id) {
        return toResponse(getEntity(id));
    }

    public CallCampaign getEntity(Long id) {
        return campaignRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Campaign", id));
    }

    @Transactional
    public CampaignResponse create(CampaignRequest request) {
        if (request.scriptId() != null) {
            scriptRepository.findByIdAndDeletedAtIsNull(request.scriptId())
                    .orElseThrow(() -> new NotFoundException("Call script", request.scriptId()));
        }
        if (request.startDate() != null && request.endDate() != null
                && request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleException("INVALID_DATES", "End date cannot be before the start date");
        }

        CallCampaign campaign = new CallCampaign();
        campaign.setName(request.name().trim());
        campaign.setDescription(request.description());
        campaign.setScriptId(request.scriptId());
        campaign.setTeamId(request.teamId());
        campaign.setTargetCalls(request.targetCalls());
        campaign.setStartDate(request.startDate());
        campaign.setEndDate(request.endDate());
        campaign.setStatus(CallCampaign.Status.DRAFT);

        CallCampaign saved = campaignRepository.save(campaign);
        auditService.record("CallCampaign", saved.getId(), AuditLog.Action.CREATE,
                "Created campaign " + saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public CampaignResponse update(Long id, CampaignRequest request) {
        CallCampaign campaign = getEntity(id);
        if (campaign.getStatus() == CallCampaign.Status.COMPLETED) {
            throw new BusinessRuleException("CAMPAIGN_COMPLETED", "A completed campaign cannot be edited");
        }
        campaign.setName(request.name().trim());
        campaign.setDescription(request.description());
        campaign.setScriptId(request.scriptId());
        campaign.setTeamId(request.teamId());
        campaign.setTargetCalls(request.targetCalls());
        campaign.setStartDate(request.startDate());
        campaign.setEndDate(request.endDate());
        return toResponse(campaignRepository.save(campaign));
    }

    /**
     * Adds leads to a campaign and spreads them across the chosen agents
     * (blueprint screen TC-12).
     */
    @Transactional
    public CampaignResponse addLeads(Long id, CampaignLeadSelection selection) {
        CallCampaign campaign = getEntity(id);
        if (campaign.getStatus() == CallCampaign.Status.COMPLETED
                || campaign.getStatus() == CallCampaign.Status.CANCELLED) {
            throw new BusinessRuleException("CAMPAIGN_CLOSED", "This campaign is no longer accepting leads");
        }

        List<Long> agents = selection.assignToUserIds().stream()
                .map(userRepository::findByIdAndDeletedAtIsNull)
                .flatMap(java.util.Optional::stream)
                .filter(user -> user.getStatus() == User.Status.ACTIVE)
                .map(User::getId)
                .toList();
        if (agents.isEmpty()) {
            throw new BusinessRuleException("NO_AGENTS", "Select at least one active telecaller");
        }

        List<Long> leadIds = resolveLeadIds(selection);
        if (leadIds.isEmpty()) {
            throw new BusinessRuleException("NO_LEADS", "No leads matched the selection");
        }

        int added = 0;
        int agentIndex = 0;
        List<CampaignLead> rows = new ArrayList<>();

        for (Long leadId : leadIds) {
            if (campaignLeadRepository.existsByCampaignIdAndLeadIdAndDeletedAtIsNull(id, leadId)) {
                continue;
            }
            CampaignLead row = new CampaignLead();
            row.setCampaignId(id);
            row.setLeadId(leadId);
            row.setAssignedTo(agents.get(agentIndex % agents.size()));
            rows.add(row);
            agentIndex++;
            added++;
        }

        campaignLeadRepository.saveAll(rows);

        campaign.setTotalLeads((int) campaignLeadRepository.countByCampaignIdAndDeletedAtIsNull(id));
        campaign.setFilterJson(writeJson(selection));
        CallCampaign saved = campaignRepository.save(campaign);

        agents.forEach(agentId -> notificationService.notify(agentId, Notification.Type.LEAD_ASSIGNED,
                "Campaign leads assigned: " + campaign.getName(),
                "You have new leads to call in this campaign",
                "CAMPAIGN", id, "/campaigns/" + id));

        auditService.record("CallCampaign", id, AuditLog.Action.UPDATE,
                "Added " + added + " lead(s) to campaign " + campaign.getName());
        return toResponse(saved);
    }

    private List<Long> resolveLeadIds(CampaignLeadSelection selection) {
        if (selection.leadIds() != null && !selection.leadIds().isEmpty()) {
            return selection.leadIds().stream().distinct().limit(MAX_CAMPAIGN_LEADS).toList();
        }
        int limit = selection.maxLeads() == null
                ? 500 : Math.min(selection.maxLeads(), MAX_CAMPAIGN_LEADS);
        Page<LeadListItem> page = leadService.search(null, selection.statusIds(), selection.sourceIds(),
                null, null, null, selection.city(), null,
                selection.createdFrom(), selection.createdTo(), null,
                PageRequest.of(0, limit, Sort.by(Sort.Direction.DESC, "createdAt")));
        return page.getContent().stream().map(LeadListItem::id).toList();
    }

    @Transactional
    public CampaignResponse changeStatus(Long id, String status) {
        CallCampaign campaign = getEntity(id);
        CallCampaign.Status target = parseStatus(status);

        if (target == CallCampaign.Status.ACTIVE && campaign.getTotalLeads() == 0) {
            throw new BusinessRuleException("CAMPAIGN_EMPTY", "Add leads before starting the campaign");
        }
        campaign.setStatus(target);
        CallCampaign saved = campaignRepository.save(campaign);
        auditService.record("CallCampaign", id, AuditLog.Action.STATUS_CHANGE, "Campaign set to " + target);
        return toResponse(saved);
    }

    public Page<CampaignLead> leads(Long id, Pageable pageable) {
        getEntity(id);
        return campaignLeadRepository.findByCampaignIdAndDeletedAtIsNull(id, pageable);
    }

    public List<CampaignAgentProgress> agentProgress(Long id) {
        getEntity(id);
        return campaignLeadRepository.progressPerAgent(id).stream()
                .map(row -> {
                    Long userId = (Long) row[0];
                    return new CampaignAgentProgress(userId, userName(userId),
                            ((Number) row[1]).longValue(),
                            row[2] == null ? 0L : ((Number) row[2]).longValue(),
                            row[3] == null ? 0L : ((Number) row[3]).longValue());
                })
                .toList();
    }

    @Transactional
    public void delete(Long id) {
        CallCampaign campaign = getEntity(id);
        if (campaign.getCalledLeads() > 0) {
            throw new BusinessRuleException("CAMPAIGN_IN_PROGRESS",
                    "Calls have already been logged for this campaign. Cancel it instead of deleting.");
        }
        campaign.softDelete();
        campaignRepository.save(campaign);
    }

    /** Refreshes the called/connected counters, used by the campaign screens. */
    @Transactional
    public CampaignResponse refreshCounters(Long id) {
        CallCampaign campaign = getEntity(id);
        campaign.setTotalLeads((int) campaignLeadRepository.countByCampaignIdAndDeletedAtIsNull(id));
        campaign.setCalledLeads((int) (campaignLeadRepository
                .countByCampaignIdAndStatusAndDeletedAtIsNull(id, CampaignLead.Status.CALLED)
                + campaignLeadRepository
                .countByCampaignIdAndStatusAndDeletedAtIsNull(id, CampaignLead.Status.CONNECTED)));
        campaign.setConnectedLeads((int) campaignLeadRepository
                .countByCampaignIdAndStatusAndDeletedAtIsNull(id, CampaignLead.Status.CONNECTED));
        return toResponse(campaignRepository.save(campaign));
    }

    private CampaignResponse toResponse(CallCampaign campaign) {
        String scriptTitle = campaign.getScriptId() == null ? null
                : scriptRepository.findByIdAndDeletedAtIsNull(campaign.getScriptId())
                        .map(CallScript::getTitle).orElse(null);
        double progress = campaign.getTotalLeads() == 0 ? 0
                : Math.round(campaign.getCalledLeads() * 1000.0 / campaign.getTotalLeads()) / 10.0;

        return new CampaignResponse(campaign.getId(), campaign.getName(), campaign.getDescription(),
                campaign.getScriptId(), scriptTitle, campaign.getTeamId(), campaign.getTargetCalls(),
                campaign.getStartDate(), campaign.getEndDate(), campaign.getStatus().name(),
                campaign.getTotalLeads(), campaign.getCalledLeads(), campaign.getConnectedLeads(),
                progress, campaign.getCreatedAt());
    }

    private CallCampaign.Status parseStatus(String raw) {
        try {
            return CallCampaign.Status.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new BusinessRuleException("INVALID_STATUS",
                    "Status must be DRAFT, ACTIVE, PAUSED, COMPLETED or CANCELLED");
        }
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }
}
