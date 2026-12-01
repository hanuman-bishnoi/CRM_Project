package com.agency.crm.telecaller.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.lead.service.LeadService;
import com.agency.crm.telecaller.dto.TelecallerDtos.CompleteFollowUpRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.FollowUpRequest;
import com.agency.crm.telecaller.dto.TelecallerDtos.FollowUpResponse;
import com.agency.crm.telecaller.entity.CallLog;
import com.agency.crm.telecaller.entity.FollowUp;
import com.agency.crm.telecaller.repository.FollowUpRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

/**
 * Follow-ups and callbacks with in-app reminders (blueprint module 4).
 *
 * <p>The lead's {@code next_follow_up_at} pointer is kept in step so the call
 * queue and the lead list can sort on it without joining this table.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class FollowUpService {

    private final FollowUpRepository followUpRepository;
    private final LeadRepository leadRepository;
    private final LeadService leadService;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final NotificationService notificationService;

    @Transactional
    public FollowUpResponse create(FollowUpRequest request) {
        if (request.leadId() == null && request.patientId() == null) {
            throw new BusinessRuleException("FOLLOW_UP_TARGET_REQUIRED",
                    "A follow-up must be linked to a lead or a patient");
        }
        if (request.scheduledAt().isBefore(Instant.now().minus(Duration.ofMinutes(5)))) {
            throw new BusinessRuleException("FOLLOW_UP_IN_PAST",
                    "Pick a future date and time for the follow-up");
        }

        Long assignee = request.assignedTo() != null ? request.assignedTo() : SecurityUtils.requireUserId();
        if (!assignee.equals(SecurityUtils.requireUserId())) {
            dataScopeResolver.assertCanAccessOwner(assignee);
        }

        Lead lead = null;
        if (request.leadId() != null) {
            lead = leadService.getEntity(request.leadId());
            dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        }

        FollowUp followUp = new FollowUp();
        followUp.setLeadId(request.leadId());
        followUp.setPatientId(request.patientId());
        followUp.setAssignedTo(assignee);
        followUp.setScheduledAt(request.scheduledAt());
        followUp.setFollowUpType(parseType(request.followUpType()));
        followUp.setPurpose(request.purpose());
        followUp.setRemindBeforeMinutes(request.remindBeforeMinutes() == null
                ? 15 : Math.max(0, request.remindBeforeMinutes()));

        FollowUp saved = followUpRepository.save(followUp);

        if (lead != null) {
            syncLeadPointer(lead.getId(), assignee);
            leadService.addActivity(lead.getId(), LeadActivity.ActivityType.FOLLOW_UP_SCHEDULED,
                    "Follow-up scheduled", request.purpose(), "FOLLOW_UP", saved.getId());
        }

        if (!assignee.equals(SecurityUtils.currentUserId())) {
            notificationService.notify(assignee, Notification.Type.FOLLOW_UP_DUE,
                    "Follow-up assigned to you",
                    request.purpose() == null ? "Scheduled follow-up" : request.purpose(),
                    "FOLLOW_UP", saved.getId(), "/follow-ups/" + saved.getId());
        }
        return toResponse(saved);
    }

    /** Called by {@link CallService} when the agent sets the next follow-up on the call form. */
    @Transactional
    public FollowUp scheduleFrom(CallLog callLog, Instant scheduledAt, String purpose) {
        FollowUp followUp = new FollowUp();
        followUp.setLeadId(callLog.getLeadId());
        followUp.setPatientId(callLog.getPatientId());
        followUp.setAssignedTo(callLog.getUserId());
        followUp.setScheduledAt(scheduledAt);
        followUp.setFollowUpType(FollowUp.FollowUpType.CALL);
        followUp.setPurpose(purpose == null || purpose.isBlank() ? "Follow-up after call" : purpose);
        FollowUp saved = followUpRepository.save(followUp);

        if (callLog.getLeadId() != null) {
            syncLeadPointer(callLog.getLeadId(), callLog.getUserId());
        }
        return saved;
    }

    @Transactional
    public FollowUpResponse complete(Long id, CompleteFollowUpRequest request) {
        FollowUp followUp = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(followUp.getAssignedTo());

        if (followUp.getStatus() == FollowUp.Status.DONE) {
            throw new BusinessRuleException("FOLLOW_UP_DONE", "This follow-up is already completed");
        }
        if (followUp.getStatus() == FollowUp.Status.CANCELLED) {
            throw new BusinessRuleException("FOLLOW_UP_CANCELLED", "This follow-up was cancelled");
        }

        followUp.setStatus(FollowUp.Status.DONE);
        followUp.setCompletedAt(Instant.now());
        followUp.setOutcomeNotes(request.outcomeNotes());
        followUp.setCallLogId(request.callLogId());
        FollowUp saved = followUpRepository.save(followUp);

        if (followUp.getLeadId() != null) {
            leadService.addActivity(followUp.getLeadId(), LeadActivity.ActivityType.FOLLOW_UP_DONE,
                    "Follow-up completed", request.outcomeNotes(), "FOLLOW_UP", id);
        }

        if (request.nextFollowUpAt() != null) {
            create(new FollowUpRequest(followUp.getLeadId(), followUp.getPatientId(),
                    followUp.getAssignedTo(), request.nextFollowUpAt(),
                    followUp.getFollowUpType().name(), "Next follow-up", 15));
        } else if (followUp.getLeadId() != null) {
            syncLeadPointer(followUp.getLeadId(), followUp.getAssignedTo());
        }
        return toResponse(saved);
    }

    @Transactional
    public FollowUpResponse reschedule(Long id, Instant newTime, String purpose) {
        FollowUp followUp = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(followUp.getAssignedTo());
        if (newTime.isBefore(Instant.now())) {
            throw new BusinessRuleException("FOLLOW_UP_IN_PAST", "Pick a future date and time");
        }
        followUp.setScheduledAt(newTime);
        followUp.setReminderSentAt(null);
        if (purpose != null && !purpose.isBlank()) {
            followUp.setPurpose(purpose);
        }
        if (followUp.getStatus() == FollowUp.Status.MISSED) {
            followUp.setStatus(FollowUp.Status.PENDING);
        }
        FollowUp saved = followUpRepository.save(followUp);
        if (followUp.getLeadId() != null) {
            syncLeadPointer(followUp.getLeadId(), followUp.getAssignedTo());
        }
        return toResponse(saved);
    }

    @Transactional
    public void cancel(Long id, String reason) {
        FollowUp followUp = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(followUp.getAssignedTo());
        followUp.setStatus(FollowUp.Status.CANCELLED);
        followUp.setOutcomeNotes(reason);
        followUpRepository.save(followUp);
        if (followUp.getLeadId() != null) {
            syncLeadPointer(followUp.getLeadId(), followUp.getAssignedTo());
        }
    }

    // ------------------------------------------------------------- queries

    public FollowUp getEntity(Long id) {
        return followUpRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Follow-up", id));
    }

    public Page<FollowUpResponse> overdue(Pageable pageable) {
        List<Long> userIds = dataScopeResolver.visibleUserIds().orElse(null);
        return followUpRepository.findOverdue(userIds, Instant.now(), pageable).map(this::toResponse);
    }

    public Page<FollowUpResponse> today(Pageable pageable) {
        ZoneId zone = ZoneId.systemDefault();
        Instant start = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        Instant end = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
        List<Long> userIds = dataScopeResolver.visibleUserIds().orElse(null);
        return followUpRepository.findPendingBetween(userIds, start, end, pageable).map(this::toResponse);
    }

    public Page<FollowUpResponse> upcoming(int days, Pageable pageable) {
        ZoneId zone = ZoneId.systemDefault();
        Instant start = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
        Instant end = LocalDate.now(zone).plusDays(Math.max(1, days)).atStartOfDay(zone).toInstant();
        List<Long> userIds = dataScopeResolver.visibleUserIds().orElse(null);
        return followUpRepository.findPendingBetween(userIds, start, end, pageable).map(this::toResponse);
    }

    public List<FollowUpResponse> forLead(Long leadId) {
        Lead lead = leadService.getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        return followUpRepository.findByLeadIdAndDeletedAtIsNullOrderByScheduledAtDesc(leadId).stream()
                .map(this::toResponse)
                .toList();
    }

    public long pendingCount(Long userId) {
        return followUpRepository.countByAssignedToAndStatusAndDeletedAtIsNull(userId, FollowUp.Status.PENDING);
    }

    public long dueBetween(Long userId, Instant from, Instant to) {
        return followUpRepository.countByUserStatusBetween(userId, FollowUp.Status.PENDING, from, to);
    }

    public long doneBetween(Long userId, Instant from, Instant to) {
        return followUpRepository.countByUserStatusBetween(userId, FollowUp.Status.DONE, from, to);
    }

    public long countByStatusBetween(FollowUp.Status status, Instant from, Instant to, List<Long> userIds) {
        return followUpRepository.countByStatusBetween(status, from, to, userIds);
    }

    // ------------------------------------------------------- jobs support

    /** Reminder job: sends in-app reminders for follow-ups whose window has opened. */
    @Transactional
    public int sendDueReminders() {
        Instant horizon = Instant.now().plus(Duration.ofMinutes(60));
        List<FollowUp> due = followUpRepository.findDueForReminder(horizon);

        List<Long> remindedIds = new java.util.ArrayList<>();
        for (FollowUp followUp : due) {
            Instant remindAt = followUp.getScheduledAt()
                    .minus(Duration.ofMinutes(followUp.getRemindBeforeMinutes()));
            if (remindAt.isAfter(Instant.now())) {
                continue;
            }
            String leadName = followUp.getLeadId() == null ? "Follow-up"
                    : leadRepository.findByIdAndDeletedAtIsNull(followUp.getLeadId())
                            .map(Lead::getName).orElse("Follow-up");
            notificationService.notify(followUp.getAssignedTo(), Notification.Type.FOLLOW_UP_DUE,
                    "Follow-up due: " + leadName,
                    followUp.getPurpose() == null ? "Scheduled follow-up" : followUp.getPurpose(),
                    "FOLLOW_UP", followUp.getId(),
                    followUp.getLeadId() == null ? null : "/leads/" + followUp.getLeadId());
            remindedIds.add(followUp.getId());
        }

        if (!remindedIds.isEmpty()) {
            followUpRepository.markRemindersSent(remindedIds, Instant.now());
        }
        return remindedIds.size();
    }

    /** Nightly job: pending follow-ups from before today become MISSED. */
    @Transactional
    public int markMissed() {
        ZoneId zone = ZoneId.systemDefault();
        Instant cutoff = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        return followUpRepository.markMissedBefore(cutoff);
    }

    // ------------------------------------------------------------ helpers

    /** Points the lead at its earliest pending follow-up, or clears it. */
    private void syncLeadPointer(Long leadId, Long assignee) {
        Optional<FollowUp> next = followUpRepository
                .findByLeadIdAndDeletedAtIsNullOrderByScheduledAtDesc(leadId).stream()
                .filter(followUp -> followUp.getStatus() == FollowUp.Status.PENDING)
                .min(java.util.Comparator.comparing(FollowUp::getScheduledAt));
        leadService.updateFollowUpPointer(leadId, next.map(FollowUp::getScheduledAt).orElse(null));
    }

    private FollowUpResponse toResponse(FollowUp followUp) {
        Lead lead = followUp.getLeadId() == null ? null
                : leadRepository.findByIdAndDeletedAtIsNull(followUp.getLeadId()).orElse(null);
        return new FollowUpResponse(followUp.getId(), followUp.getLeadId(),
                lead == null ? null : lead.getName(), lead == null ? null : lead.getPhone(),
                followUp.getPatientId(), followUp.getAssignedTo(), userName(followUp.getAssignedTo()),
                followUp.getScheduledAt(), followUp.getFollowUpType().name(), followUp.getPurpose(),
                followUp.getStatus().name(), followUp.isOverdue(), followUp.getCompletedAt(),
                followUp.getOutcomeNotes());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private FollowUp.FollowUpType parseType(String raw) {
        if (raw == null || raw.isBlank()) {
            return FollowUp.FollowUpType.CALL;
        }
        try {
            return FollowUp.FollowUpType.valueOf(raw.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleException("INVALID_FOLLOW_UP_TYPE",
                    "Type must be CALL, CALLBACK, VISIT, MESSAGE or REFILL");
        }
    }
}
