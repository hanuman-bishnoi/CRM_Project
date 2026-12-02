package com.agency.crm.refill.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.patient.entity.Patient;
import com.agency.crm.patient.repository.PatientRepository;
import com.agency.crm.refill.dto.RefillDtos.CampaignRequest;
import com.agency.crm.refill.dto.RefillDtos.CampaignResponse;
import com.agency.crm.refill.entity.ReminderCampaign;
import com.agency.crm.refill.entity.ReminderLog;
import com.agency.crm.refill.entity.RefillSchedule;
import com.agency.crm.refill.repository.RefillScheduleRepository;
import com.agency.crm.refill.repository.ReminderCampaignRepository;
import com.agency.crm.refill.repository.ReminderLogRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.task.entity.Task;
import com.agency.crm.task.service.TaskService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Themed reminder campaigns: win-back drives, festival offers, adherence check rounds. */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class ReminderCampaignService {

    /** Guard against a filter that accidentally matches every patient. */
    private static final int MAX_TARGETS = 500;

    private final ReminderCampaignRepository campaignRepository;
    private final ReminderLogRepository reminderRepository;
    private final RefillScheduleRepository scheduleRepository;
    private final PatientRepository patientRepository;
    private final TaskService taskService;
    private final ObjectMapper objectMapper;
    private final AuditService auditService;

    public List<CampaignResponse> list() {
        return campaignRepository.findByDeletedAtIsNullOrderByCreatedAtDesc().stream()
                .map(this::toResponse).toList();
    }

    public CampaignResponse get(Long id) {
        return toResponse(require(id));
    }

    @Transactional
    public CampaignResponse create(CampaignRequest request) {
        ReminderCampaign campaign = new ReminderCampaign();
        apply(campaign, request);
        ReminderCampaign saved = campaignRepository.save(campaign);
        auditService.record("ReminderCampaign", saved.getId(), AuditLog.Action.CREATE,
                "Created reminder campaign " + saved.getName());
        return toResponse(saved);
    }

    @Transactional
    public CampaignResponse update(Long id, CampaignRequest request) {
        ReminderCampaign campaign = require(id);
        if (campaign.getStatus() != ReminderCampaign.Status.DRAFT) {
            throw new BusinessRuleException("CAMPAIGN_LOCKED", "Only a draft campaign can be edited");
        }
        apply(campaign, request);
        return toResponse(campaignRepository.save(campaign));
    }

    @Transactional
    public CampaignResponse changeStatus(Long id, String status) {
        ReminderCampaign campaign = require(id);
        ReminderCampaign.Status target;
        try {
            target = ReminderCampaign.Status.valueOf(status.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_STATUS", "Unknown status: " + status);
        }
        if (target == ReminderCampaign.Status.ACTIVE
                && campaign.getStatus() == ReminderCampaign.Status.DRAFT) {
            throw new BusinessRuleException("USE_LAUNCH", "Launch the campaign to activate it");
        }
        if (campaign.getStatus() == ReminderCampaign.Status.COMPLETED
                || campaign.getStatus() == ReminderCampaign.Status.CANCELLED) {
            throw new BusinessRuleException("CAMPAIGN_CLOSED", "This campaign is already closed");
        }
        campaign.setStatus(target);
        auditService.record("ReminderCampaign", id, AuditLog.Action.STATUS_CHANGE, "Status -> " + target);
        return toResponse(campaignRepository.save(campaign));
    }

    /** Builds the target list, opens a call task for each target and activates the campaign. */
    @Transactional
    public CampaignResponse launch(Long id) {
        ReminderCampaign campaign = require(id);
        if (campaign.getStatus() != ReminderCampaign.Status.DRAFT
                && campaign.getStatus() != ReminderCampaign.Status.PAUSED) {
            throw new BusinessRuleException("CAMPAIGN_LOCKED", "This campaign is " + campaign.getStatus());
        }
        if (campaign.getStatus() == ReminderCampaign.Status.PAUSED) {
            campaign.setStatus(ReminderCampaign.Status.ACTIVE);
            return toResponse(campaignRepository.save(campaign));
        }

        LocalDate dueDate = campaign.getStartDate() != null && campaign.getStartDate().isAfter(LocalDate.now())
                ? campaign.getStartDate() : LocalDate.now();
        int targets = campaign.getCampaignType() == ReminderCampaign.CampaignType.REFILL
                ? targetRefills(campaign, dueDate) : targetPatients(campaign, dueDate);

        campaign.setTotalTargets(targets);
        campaign.setStatus(ReminderCampaign.Status.ACTIVE);
        auditService.record("ReminderCampaign", id, AuditLog.Action.STATUS_CHANGE,
                "Launched with " + targets + " targets");
        return toResponse(campaignRepository.save(campaign));
    }

    private int targetRefills(ReminderCampaign campaign, LocalDate today) {
        int count = 0;
        LocalDate horizon = campaign.getEndDate() != null ? campaign.getEndDate() : today.plusDays(7);
        for (RefillSchedule schedule : scheduleRepository.findReminderDue(TenantContext.require(), horizon)) {
            if (count >= MAX_TARGETS) {
                break;
            }
            ReminderLog entry = reminderRepository.findByRefillScheduleIdAndDueDateAndReminderType(
                    schedule.getId(), schedule.getNextRefillDate(), ReminderLog.ReminderType.REFILL_CALL)
                    .orElse(null);
            if (entry == null) {
                entry = newLog(campaign, schedule.getPatientId(), schedule.getAssignedTo(),
                        ReminderLog.ReminderType.REFILL_CALL, schedule.getNextRefillDate());
                entry.setRefillScheduleId(schedule.getId());
            } else if (entry.getCampaignId() == null) {
                entry.setCampaignId(campaign.getId());
            }
            reminderRepository.save(entry);
            count++;
        }
        return count;
    }

    private int targetPatients(ReminderCampaign campaign, LocalDate dueDate) {
        JsonNode filter = parseFilter(campaign.getTargetFilter());
        boolean defaultChronic = campaign.getCampaignType() == ReminderCampaign.CampaignType.ADHERENCE
                || campaign.getCampaignType() == ReminderCampaign.CampaignType.HEALTH_CHECK;
        boolean chronicOnly = filter.has("chronicOnly") ? filter.get("chronicOnly").asBoolean() : defaultChronic;
        Integer lastOrderBeforeDays = filter.has("lastOrderBeforeDays")
                ? filter.get("lastOrderBeforeDays").asInt() : null;
        Instant cutoff = lastOrderBeforeDays == null ? null
                : Instant.now().minusSeconds(lastOrderBeforeDays * 86400L);

        Specification<Patient> specification = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            predicates.add(builder.equal(root.get("status"), Patient.Status.ACTIVE));
            if (chronicOnly) {
                predicates.add(builder.isTrue(root.get("chronic")));
            }
            if (cutoff != null) {
                predicates.add(builder.or(builder.isNull(root.get("lastOrderAt")),
                        builder.lessThan(root.get("lastOrderAt"), cutoff)));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };

        ReminderLog.ReminderType type = switch (campaign.getCampaignType()) {
            case ADHERENCE -> ReminderLog.ReminderType.ADHERENCE_CALL;
            case PAYMENT_DUE -> ReminderLog.ReminderType.PAYMENT_CALL;
            default -> ReminderLog.ReminderType.REFILL_MESSAGE;
        };

        int count = 0;
        for (Patient patient : patientRepository.findAll(specification,
                PageRequest.of(0, MAX_TARGETS)).getContent()) {
            Long assignee = patient.getAssignedTo() != null ? patient.getAssignedTo()
                    : SecurityUtils.currentUserId();
            if (assignee == null) {
                continue;
            }
            ReminderLog entry = newLog(campaign, patient.getId(), assignee, type, dueDate);
            Task task = taskService.createSystemTask(campaign.getName() + ": " + patient.getName(),
                    "Campaign call for " + patient.getName() + " (" + patient.getPhone() + ")",
                    assignee, Task.TaskType.CALL, Task.Priority.MEDIUM,
                    dueDate.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant(),
                    "REMINDER_CAMPAIGN", campaign.getId());
            entry.setTaskId(task.getId());
            reminderRepository.save(entry);
            count++;
        }
        return count;
    }

    private ReminderLog newLog(ReminderCampaign campaign, Long patientId, Long assignee,
                               ReminderLog.ReminderType type, LocalDate dueDate) {
        ReminderLog entry = new ReminderLog();
        entry.setCampaignId(campaign.getId());
        entry.setPatientId(patientId);
        entry.setAssignedTo(assignee);
        entry.setReminderType(type);
        entry.setDueDate(dueDate);
        entry.setStatus(ReminderLog.Status.PENDING);
        return entry;
    }

    private JsonNode parseFilter(String raw) {
        try {
            return raw == null || raw.isBlank() ? objectMapper.createObjectNode() : objectMapper.readTree(raw);
        } catch (Exception ex) {
            throw new BusinessRuleException("INVALID_FILTER", "The target filter is not valid JSON");
        }
    }

    private void apply(ReminderCampaign campaign, CampaignRequest request) {
        campaign.setName(request.name().trim());
        if (request.campaignType() != null && !request.campaignType().isBlank()) {
            try {
                campaign.setCampaignType(ReminderCampaign.CampaignType
                        .valueOf(request.campaignType().trim().toUpperCase()));
            } catch (IllegalArgumentException ex) {
                throw new BusinessRuleException("INVALID_TYPE", "Unknown campaign type: " + request.campaignType());
            }
        }
        if (request.startDate() != null && request.endDate() != null
                && request.endDate().isBefore(request.startDate())) {
            throw new BusinessRuleException("INVALID_DATES", "The end date is before the start date");
        }
        parseFilter(request.targetFilter());
        campaign.setTemplateId(request.templateId());
        campaign.setTargetFilter(request.targetFilter() == null || request.targetFilter().isBlank()
                ? null : request.targetFilter());
        campaign.setTeamId(request.teamId());
        campaign.setStartDate(request.startDate());
        campaign.setEndDate(request.endDate());
    }

    private ReminderCampaign require(Long id) {
        return campaignRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Reminder campaign", id));
    }

    private CampaignResponse toResponse(ReminderCampaign campaign) {
        long pending = 0;
        long converted = 0;
        if (campaign.getId() != null) {
            pending = reminderRepository.countByCampaignIdAndStatusAndDeletedAtIsNull(
                    campaign.getId(), ReminderLog.Status.PENDING);
            converted = reminderRepository.countByCampaignIdAndStatusAndDeletedAtIsNull(
                    campaign.getId(), ReminderLog.Status.CONVERTED);
        }
        int total = campaign.getTotalTargets();
        int contacted = (int) Math.max(0, total - pending);
        double conversion = total == 0 ? 0 : Math.round(converted * 1000.0 / total) / 10.0;
        return new CampaignResponse(campaign.getId(), campaign.getName(), campaign.getCampaignType().name(),
                campaign.getTemplateId(), campaign.getTargetFilter(), campaign.getTeamId(),
                campaign.getStartDate(), campaign.getEndDate(), campaign.getStatus().name(), total,
                contacted, (int) converted, conversion);
    }
}
