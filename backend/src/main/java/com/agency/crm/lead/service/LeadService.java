package com.agency.crm.lead.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.redis.RedisKeys;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.lead.dto.LeadDtos.AddNoteRequest;
import com.agency.crm.lead.dto.LeadDtos.ActivityResponse;
import com.agency.crm.lead.dto.LeadDtos.AssignRequest;
import com.agency.crm.lead.dto.LeadDtos.BulkAssignRequest;
import com.agency.crm.lead.dto.LeadDtos.BulkStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.ChangeStatusRequest;
import com.agency.crm.lead.dto.LeadDtos.CreateLeadRequest;
import com.agency.crm.lead.dto.LeadDtos.DuplicateCheckResponse;
import com.agency.crm.lead.dto.LeadDtos.LeadListItem;
import com.agency.crm.lead.dto.LeadDtos.LeadResponse;
import com.agency.crm.lead.dto.LeadDtos.NoteResponse;
import com.agency.crm.lead.dto.LeadDtos.TagResponse;
import com.agency.crm.lead.dto.LeadDtos.UpdateLeadRequest;
import com.agency.crm.lead.entity.CustomFieldDef;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.entity.LeadAssignment;
import com.agency.crm.lead.entity.LeadNote;
import com.agency.crm.lead.entity.LeadSource;
import com.agency.crm.lead.entity.LeadStatus;
import com.agency.crm.lead.entity.LeadTag;
import com.agency.crm.lead.entity.LeadTagMap;
import com.agency.crm.lead.repository.LeadActivityRepository;
import com.agency.crm.lead.repository.LeadNoteRepository;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.lead.repository.LeadSourceRepository;
import com.agency.crm.lead.repository.LeadStatusRepository;
import com.agency.crm.lead.repository.LeadTagMapRepository;
import com.agency.crm.lead.repository.LeadTagRepository;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.SettingsService;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Lead management (blueprint module 3).
 *
 * <p>Rules enforced here rather than in the UI:
 * <ul>
 *   <li>duplicate phone or email is rejected with a link to the existing lead</li>
 *   <li>a lead in a closed status cannot be edited</li>
 *   <li>a status that requires a reason cannot be set without one</li>
 *   <li>a user only sees leads inside their data scope</li>
 *   <li>two parallel creates of the same phone cannot both win (Redis lock)</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class LeadService {

    private static final String ENTITY = "Lead";

    private final LeadRepository leadRepository;
    private final LeadSourceRepository sourceRepository;
    private final LeadStatusRepository statusRepository;
    private final LeadNoteRepository noteRepository;
    private final LeadActivityRepository activityRepository;
    private final LeadTagRepository tagRepository;
    private final LeadTagMapRepository tagMapRepository;
    private final UserRepository userRepository;
    private final LeadAssignmentService assignmentService;
    private final CustomFieldService customFieldService;
    private final DataScopeResolver dataScopeResolver;
    private final NotificationService notificationService;
    private final AuditService auditService;
    private final SettingsService settingsService;
    private final StringRedisTemplate redis;
    private final LeadDuplicateService duplicateService;

    // ------------------------------------------------------------- queries

    public Page<LeadListItem> search(String query, List<Long> statusIds, List<Long> sourceIds,
                                     Long assignedTo, Long teamId, Long branchId, String city,
                                     List<Long> tagIds, Instant createdFrom, Instant createdTo,
                                     Boolean followUpOverdue, Pageable pageable) {
        Specification<Lead> specification = baseSpecification()
                .and(textSearch(query))
                .and(inList("statusId", statusIds))
                .and(inList("sourceId", sourceIds))
                .and(equals("assignedTo", assignedTo))
                .and(equals("teamId", teamId))
                .and(equals("branchId", branchId))
                .and(equalsIgnoreCase("city", city))
                .and(createdBetween(createdFrom, createdTo))
                .and(overdueFollowUp(followUpOverdue))
                .and(taggedWith(tagIds));

        return leadRepository.findAll(specification, pageable).map(this::toListItem);
    }

    public LeadResponse get(Long id) {
        Lead lead = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        return toResponse(lead);
    }

    public Lead getEntity(Long id) {
        return leadRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException(ENTITY, id));
    }

    /** Kanban columns: lead counts per status inside the caller's scope. */
    public Map<Long, Long> countsByStatus() {
        List<Long> visibleUserIds = dataScopeResolver.visibleUserIds().orElse(null);
        return leadRepository.countByStatus(visibleUserIds).stream()
                .filter(row -> row[0] != null)
                .collect(Collectors.toMap(row -> (Long) row[0], row -> (Long) row[1]));
    }

    public Page<LeadListItem> stale(Integer hours, Long assignedTo, Pageable pageable) {
        int staleHours = hours != null ? hours : settingsService.getInt("lead.stale_after_hours", 48);
        Instant cutoff = Instant.now().minus(Duration.ofHours(staleHours));
        Long owner = resolveOwnerFilter(assignedTo);
        return leadRepository.findStale(cutoff, owner, pageable).map(this::toListItem);
    }

    /** Today's call list for a telecaller (blueprint screen TC-01). */
    public List<LeadListItem> callQueue(Long userId, int limit) {
        Long target = userId == null ? SecurityUtils.requireUserId() : userId;
        if (!Objects.equals(target, SecurityUtils.requireUserId())) {
            dataScopeResolver.assertCanAccessOwner(target);
        }
        Instant endOfToday = Instant.now().plus(Duration.ofHours(12));
        return leadRepository.findCallQueue(target, endOfToday, PageRequest.of(0, Math.min(limit, 200)))
                .stream()
                .map(this::toListItem)
                .toList();
    }

    public DuplicateCheckResponse checkDuplicate(String phone, String email) {
        List<Lead> matches = leadRepository.findPossibleDuplicates(phone, email == null ? "" : email);
        if (matches.isEmpty()) {
            return new DuplicateCheckResponse(false, List.of(), null);
        }
        boolean phoneMatch = matches.stream().anyMatch(lead ->
                phone.equals(lead.getPhone()) || phone.equals(lead.getAltPhone()));
        return new DuplicateCheckResponse(true,
                matches.stream().filter(this::canViewDuplicate).map(this::toListItem).toList(),
                phoneMatch ? "phone" : "email");
    }

    private boolean canViewDuplicate(Lead lead) {
        return dataScopeResolver.canAccessOwner(lead.getAssignedTo());
    }

    // -------------------------------------------------------------- writes

    @Transactional
    public LeadResponse create(CreateLeadRequest request) {
        String phone = request.phone().trim();
        String lockKey = RedisKeys.leadDuplicateLock(TenantContext.require(), phone);

        // Short Redis lock so two simultaneous submissions cannot both insert.
        Boolean acquired = redis.opsForValue().setIfAbsent(lockKey, "1", RedisKeys.LEAD_LOCK_TTL);
        if (Boolean.FALSE.equals(acquired)) {
            throw new BusinessRuleException("LEAD_IN_PROGRESS",
                    "This phone number is being added right now. Please check again in a moment.");
        }

        try {
            var duplicates = new java.util.LinkedHashSet<>(leadRepository.findPossibleDuplicates(phone,
                    request.email() == null ? "" : request.email()));
            if (request.altPhone() != null && !request.altPhone().isBlank() && !request.altPhone().equals(phone)) {
                duplicates.addAll(leadRepository.findPossibleDuplicates(request.altPhone(), ""));
            }
            boolean keepDuplicate = request.forceCreate() && !duplicates.isEmpty()
                    && SecurityUtils.hasPermission("LEAD_MERGE") && duplicates.stream().allMatch(this::canViewDuplicate);
            if (!duplicates.isEmpty() && !keepDuplicate) {
                Long existingId = duplicates.stream().filter(this::canViewDuplicate).map(Lead::getId)
                        .findFirst().orElse(null);
                throw new DuplicateException("A lead with this phone or email already exists",
                        "phone", phone, existingId);
            }

            LeadStatus status = request.statusId() != null
                    ? requireStatus(request.statusId())
                    : statusRepository.findFirstByDefaultStatusTrueAndDeletedAtIsNull()
                            .orElseThrow(() -> new BusinessRuleException("NO_DEFAULT_STATUS",
                                    "No default lead status is configured"));
            LeadSource source = requireSource(request.sourceId());

            Lead lead = new Lead();
            lead.setName(request.name().trim());
            lead.setPhone(phone);
            lead.setDuplicateKept(keepDuplicate);
            lead.setAltPhone(blankToNull(request.altPhone()));
            lead.setEmail(blankToNull(request.email()));
            lead.setSourceId(source.getId());
            lead.setStatusId(status.getId());
            lead.setBranchId(request.branchId());
            lead.setTeamId(request.teamId());
            lead.setCity(request.city());
            lead.setState(request.state());
            lead.setPincode(blankToNull(request.pincode()));
            lead.setAddress(request.address());
            lead.setRequirement(request.requirement());
            lead.setBudget(request.budget());
            lead.setNextFollowUpAt(request.nextFollowUpAt());

            Lead saved = leadRepository.save(lead);

            if (request.assignedTo() != null) {
                assignmentService.assign(saved, request.assignedTo(),
                        LeadAssignment.Method.MANUAL, "Assigned while creating the lead");
                notifyAssignee(saved, request.assignedTo());
            } else {
                autoAssignIfConfigured(saved);
            }

            replaceTags(saved.getId(), request.tagIds());
            customFieldService.saveValues(CustomFieldDef.EntityType.LEAD, saved.getId(), request.customFields());

            activityRepository.save(LeadActivity.of(saved.getId(), LeadActivity.ActivityType.CREATED,
                    "Lead created", "Source: " + source.getName()));
            auditService.record(ENTITY, saved.getId(), AuditLog.Action.CREATE,
                    "Created lead " + saved.getName());

            leadRepository.save(saved);
            if (keepDuplicate) {
                leadRepository.flush();
                duplicates.forEach(existing -> duplicateService.recordKept(saved.getId(), existing.getId()));
            }
            return toResponse(saved);
        } finally {
            redis.delete(lockKey);
        }
    }

    @Transactional
    public LeadResponse update(Long id, UpdateLeadRequest request) {
        Lead lead = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        assertEditable(lead);

        if (!lead.getPhone().equals(request.phone().trim())) {
            leadRepository.findPossibleDuplicates(request.phone().trim(), "")
                    .stream()
                    .filter(other -> !other.getId().equals(id))
                    .findFirst()
                    .ifPresent(other -> {
                        throw new DuplicateException("Another lead already uses this phone number",
                                "phone", request.phone(), canViewDuplicate(other) ? other.getId() : null);
                    });
        }

        Map<String, Object> before = snapshot(lead);

        lead.setName(request.name().trim());
        lead.setPhone(request.phone().trim());
        lead.setAltPhone(blankToNull(request.altPhone()));
        lead.setEmail(blankToNull(request.email()));
        if (request.sourceId() != null) {
            lead.setSourceId(requireSource(request.sourceId()).getId());
        }
        lead.setBranchId(request.branchId());
        lead.setTeamId(request.teamId());
        lead.setCity(request.city());
        lead.setState(request.state());
        lead.setPincode(blankToNull(request.pincode()));
        lead.setAddress(request.address());
        lead.setRequirement(request.requirement());
        lead.setBudget(request.budget());

        Lead saved = leadRepository.save(lead);

        if (request.tagIds() != null) {
            replaceTags(id, request.tagIds());
        }
        if (request.customFields() != null) {
            customFieldService.saveValues(CustomFieldDef.EntityType.LEAD, id, request.customFields());
        }

        activityRepository.save(LeadActivity.of(id, LeadActivity.ActivityType.UPDATED,
                "Lead details updated", null));
        auditService.recordChange(ENTITY, id, AuditLog.Action.UPDATE, before, snapshot(saved));
        return toResponse(saved);
    }

    @Transactional
    public LeadResponse changeStatus(Long id, ChangeStatusRequest request) {
        Lead lead = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

        LeadStatus target = requireStatus(request.statusId());
        LeadStatus current = statusRepository.findByIdAndDeletedAtIsNull(lead.getStatusId()).orElse(null);

        if (current != null && current.getId().equals(target.getId())) {
            return toResponse(lead);
        }
        if (target.isRequiresReason() && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED",
                    "A reason is required to move a lead to " + target.getName());
        }
        if (current != null && current.isClosed() && !SecurityUtils.hasPermission("LEAD_VIEW_ALL")) {
            throw new BusinessRuleException("LEAD_CLOSED",
                    "This lead is closed. Ask a manager to reopen it.");
        }

        lead.setStatusId(target.getId());
        if (target.getStageType() == LeadStatus.StageType.LOST) {
            lead.setLostReason(request.reason());
        }
        Lead saved = leadRepository.save(lead);

        LeadActivity activity = LeadActivity.of(id, LeadActivity.ActivityType.STATUS_CHANGED,
                "Status changed to " + target.getName(), request.reason());
        activity.setRefType("LEAD_STATUS");
        activity.setRefId(target.getId());
        activityRepository.save(activity);

        auditService.record(ENTITY, id, AuditLog.Action.STATUS_CHANGE,
                "Status: " + (current == null ? "?" : current.getName()) + " -> " + target.getName());
        return toResponse(saved);
    }

    @Transactional
    public LeadResponse assign(Long id, AssignRequest request) {
        Lead lead = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

        assignmentService.assign(lead, request.userId(), LeadAssignment.Method.MANUAL, request.reason());
        Lead saved = leadRepository.save(lead);
        notifyAssignee(saved, request.userId());
        auditService.record(ENTITY, id, AuditLog.Action.UPDATE, "Assigned to user " + request.userId());
        return toResponse(saved);
    }

    @Transactional
    public Map<String, Object> bulkAssign(BulkAssignRequest request) {
        if (!request.roundRobin() && request.userId() == null) {
            throw new BusinessRuleException("ASSIGNEE_REQUIRED",
                    "Pick a user, or switch on round-robin with a team");
        }
        if (request.roundRobin() && request.teamId() == null) {
            throw new BusinessRuleException("TEAM_REQUIRED", "Round-robin needs a team");
        }

        int assigned = 0;
        List<String> skipped = new ArrayList<>();

        for (Long leadId : request.leadIds()) {
            try {
                Lead lead = getEntity(leadId);
                dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

                Long target = request.roundRobin()
                        ? assignmentService.nextRoundRobinUser(request.teamId()).orElse(null)
                        : request.userId();
                if (target == null) {
                    skipped.add("Lead " + leadId + ": no active member in the team");
                    continue;
                }
                if (request.roundRobin()) {
                    lead.setTeamId(request.teamId());
                }
                assignmentService.assign(lead, target,
                        request.roundRobin() ? LeadAssignment.Method.ROUND_ROBIN : LeadAssignment.Method.BULK,
                        request.reason());
                leadRepository.save(lead);
                notifyAssignee(lead, target);
                assigned++;
            } catch (RuntimeException ex) {
                skipped.add("Lead " + leadId + ": " + ex.getMessage());
            }
        }

        auditService.record(ENTITY, null, AuditLog.Action.UPDATE,
                "Bulk assigned " + assigned + " lead(s)");
        return Map.of("assigned", assigned, "skipped", skipped);
    }

    @Transactional
    public Map<String, Object> bulkChangeStatus(BulkStatusRequest request) {
        LeadStatus target = requireStatus(request.statusId());
        if (target.isRequiresReason() && (request.reason() == null || request.reason().isBlank())) {
            throw new BusinessRuleException("REASON_REQUIRED",
                    "A reason is required to move leads to " + target.getName());
        }

        int updated = 0;
        List<String> skipped = new ArrayList<>();
        for (Long leadId : request.leadIds()) {
            try {
                changeStatus(leadId, new ChangeStatusRequest(request.statusId(), request.reason()));
                updated++;
            } catch (RuntimeException ex) {
                skipped.add("Lead " + leadId + ": " + ex.getMessage());
            }
        }
        return Map.of("updated", updated, "skipped", skipped);
    }

    @Transactional
    public void softDelete(Long id) {
        Lead lead = getEntity(id);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        lead.softDelete();
        leadRepository.save(lead);
        auditService.record(ENTITY, id, AuditLog.Action.DELETE, "Deleted lead " + lead.getName());
    }

    @Transactional
    public void restore(Long id) {
        Lead lead = leadRepository.findById(id)
                .orElseThrow(() -> new NotFoundException(ENTITY, id));
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        if (lead.getMergedIntoId() != null) {
            throw new BusinessRuleException("LEAD_MERGED", "This lead was merged into lead " + lead.getMergedIntoId());
        }
        lead.restore();
        leadRepository.save(lead);
        auditService.record(ENTITY, id, AuditLog.Action.RESTORE, "Restored lead " + lead.getName());
    }

    /** Called by the patient and customer modules once a lead is converted. */
    @Transactional
    public void markConverted(Long leadId, Long patientId, Long customerId, String detail) {
        Lead lead = getEntity(leadId);
        lead.setConvertedAt(Instant.now());
        lead.setPatientId(patientId);
        lead.setCustomerId(customerId);

        statusRepository.findByCodeAndDeletedAtIsNull("WON")
                .ifPresent(status -> lead.setStatusId(status.getId()));

        leadRepository.save(lead);
        LeadActivity activity = LeadActivity.of(leadId, LeadActivity.ActivityType.CONVERTED,
                "Lead converted", detail);
        activity.setRefType(patientId != null ? "PATIENT" : "CUSTOMER");
        activity.setRefId(patientId != null ? patientId : customerId);
        activityRepository.save(activity);
        auditService.record(ENTITY, leadId, AuditLog.Action.UPDATE, "Converted: " + detail);
    }

    /** Keeps the lead's follow-up pointer in step with the follow-ups table. */
    @Transactional
    public void updateFollowUpPointer(Long leadId, Instant nextFollowUpAt) {
        leadRepository.setNextFollowUp(leadId, nextFollowUpAt);
    }

    @Transactional
    public void recordContact(Long leadId, Instant when) {
        leadRepository.touchLastContacted(leadId, when);
    }

    // --------------------------------------------------------------- notes

    public List<NoteResponse> listNotes(Long leadId) {
        Lead lead = getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        return noteRepository.findByLeadIdAndDeletedAtIsNullOrderByPinnedDescCreatedAtDesc(leadId).stream()
                .map(note -> new NoteResponse(note.getId(), note.getNote(), note.isPinned(),
                        note.getCreatedBy(), userName(note.getCreatedBy()), note.getCreatedAt()))
                .toList();
    }

    @Transactional
    public NoteResponse addNote(Long leadId, AddNoteRequest request) {
        Lead lead = getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());

        LeadNote note = new LeadNote();
        note.setLeadId(leadId);
        note.setNote(request.note().trim());
        note.setPinned(request.pinned());
        LeadNote saved = noteRepository.save(note);

        activityRepository.save(LeadActivity.of(leadId, LeadActivity.ActivityType.NOTE_ADDED,
                "Note added", truncate(request.note(), 200)));

        return new NoteResponse(saved.getId(), saved.getNote(), saved.isPinned(),
                saved.getCreatedBy(), userName(saved.getCreatedBy()), saved.getCreatedAt());
    }

    @Transactional
    public void deleteNote(Long leadId, Long noteId) {
        LeadNote note = noteRepository.findById(noteId)
                .orElseThrow(() -> new NotFoundException("Note", noteId));
        if (!note.getLeadId().equals(leadId)) {
            throw new NotFoundException("Note", noteId);
        }
        note.softDelete();
        noteRepository.save(note);
    }

    // ------------------------------------------------------------ timeline

    public Page<ActivityResponse> timeline(Long leadId, Pageable pageable) {
        Lead lead = getEntity(leadId);
        dataScopeResolver.assertCanAccessOwner(lead.getAssignedTo());
        return activityRepository
                .findByLeadIdAndDeletedAtIsNullOrderByOccurredAtDesc(leadId, pageable)
                .map(activity -> new ActivityResponse(activity.getId(),
                        activity.getActivityType().name(), activity.getTitle(), activity.getDetail(),
                        activity.getRefType(), activity.getRefId(), activity.getCreatedBy(),
                        userName(activity.getCreatedBy()), activity.getOccurredAt()));
    }

    /** Other modules append to the timeline through this. */
    @Transactional
    public void addActivity(Long leadId, LeadActivity.ActivityType type, String title, String detail,
                            String refType, Long refId) {
        LeadActivity activity = LeadActivity.of(leadId, type, title, detail);
        activity.setRefType(refType);
        activity.setRefId(refId);
        activityRepository.save(activity);
    }

    // ---------------------------------------------------------------- tags

    @Transactional
    public void replaceTags(Long leadId, List<Long> tagIds) {
        if (tagIds == null) {
            return;
        }
        tagMapRepository.deleteByLeadId(leadId);
        if (tagIds.isEmpty()) {
            return;
        }
        List<LeadTagMap> links = tagIds.stream()
                .distinct()
                .filter(tagId -> tagRepository.findByIdAndDeletedAtIsNull(tagId).isPresent())
                .map(tagId -> LeadTagMap.of(leadId, tagId))
                .toList();
        tagMapRepository.saveAll(links);
    }

    // ------------------------------------------------------------- helpers

    private void autoAssignIfConfigured(Lead lead) {
        String mode = settingsService.getString("lead.auto_assign", "NONE");
        if (!"ROUND_ROBIN".equalsIgnoreCase(mode)) {
            return;
        }
        LocalTime start = settingsService.getTime("work.start_time", null);
        LocalTime end = settingsService.getTime("work.end_time", null);
        assignmentService.autoAssign(lead, lead.getTeamId(), start != null && end != null, start, end);
        if (lead.getAssignedTo() != null) {
            notifyAssignee(lead, lead.getAssignedTo());
        }
    }

    private void notifyAssignee(Lead lead, Long userId) {
        if (userId == null || userId.equals(SecurityUtils.currentUserId())) {
            return;
        }
        notificationService.notify(userId, Notification.Type.LEAD_ASSIGNED,
                "New lead assigned: " + lead.getName(),
                lead.getPhone() + (lead.getCity() == null ? "" : " - " + lead.getCity()),
                "LEAD", lead.getId(), "/leads/" + lead.getId());
    }

    private void assertEditable(Lead lead) {
        statusRepository.findByIdAndDeletedAtIsNull(lead.getStatusId())
                .filter(LeadStatus::isClosed)
                .ifPresent(status -> {
                    if (!SecurityUtils.hasPermission("LEAD_VIEW_ALL")) {
                        throw new BusinessRuleException("LEAD_CLOSED",
                                "This lead is " + status.getName() + " and cannot be edited");
                    }
                });
    }

    /**
     * Resolves the owner filter for queries that cannot use a Specification.
     * A caller with OWN scope is pinned to their own leads; wider scopes may
     * pass no filter at all.
     */
    private Long resolveOwnerFilter(Long requested) {
        if (requested != null) {
            dataScopeResolver.assertCanAccessOwner(requested);
            return requested;
        }
        return SecurityUtils.currentScope() == com.agency.crm.common.security.DataScope.OWN
                ? SecurityUtils.requireUserId()
                : null;
    }

    private LeadStatus requireStatus(Long statusId) {
        return statusRepository.findByIdAndDeletedAtIsNull(statusId)
                .orElseThrow(() -> new NotFoundException("Lead status", statusId));
    }

    private LeadSource requireSource(Long sourceId) {
        return sourceRepository.findByIdAndDeletedAtIsNull(sourceId)
                .orElseThrow(() -> new NotFoundException("Lead source", sourceId));
    }

    // ------------------------------------------------------ specifications

    /** Soft delete plus the caller's data scope, applied to every query. */
    private Specification<Lead> baseSpecification() {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.isNull(root.get("deletedAt")));
            dataScopeResolver.visibleUserIds().ifPresent(userIds -> {
                if (userIds.isEmpty()) {
                    predicates.add(builder.disjunction());
                } else {
                    predicates.add(builder.or(
                            root.get("assignedTo").in(userIds),
                            builder.isNull(root.get("assignedTo"))));
                }
            });
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private Specification<Lead> textSearch(String query) {
        return (root, criteriaQuery, builder) -> {
            if (query == null || query.isBlank()) {
                return null;
            }
            String like = "%" + query.trim().toLowerCase() + "%";
            return builder.or(
                    builder.like(builder.lower(root.get("name")), like),
                    builder.like(root.get("phone"), like),
                    builder.like(root.get("altPhone"), like),
                    builder.like(builder.lower(root.get("email")), like),
                    builder.like(builder.lower(root.get("city")), like));
        };
    }

    private Specification<Lead> inList(String field, List<Long> values) {
        return (root, criteriaQuery, builder) ->
                values == null || values.isEmpty() ? null : root.get(field).in(values);
    }

    private Specification<Lead> equals(String field, Long value) {
        return (root, criteriaQuery, builder) ->
                value == null ? null : builder.equal(root.get(field), value);
    }

    private Specification<Lead> equalsIgnoreCase(String field, String value) {
        return (root, criteriaQuery, builder) -> value == null || value.isBlank() ? null
                : builder.equal(builder.lower(root.get(field)), value.trim().toLowerCase());
    }

    private Specification<Lead> createdBetween(Instant from, Instant to) {
        return (root, criteriaQuery, builder) -> {
            if (from == null && to == null) {
                return null;
            }
            if (from != null && to != null) {
                return builder.between(root.get("createdAt"), from, to);
            }
            return from != null
                    ? builder.greaterThanOrEqualTo(root.get("createdAt"), from)
                    : builder.lessThanOrEqualTo(root.get("createdAt"), to);
        };
    }

    private Specification<Lead> overdueFollowUp(Boolean overdue) {
        return (root, criteriaQuery, builder) -> {
            if (overdue == null) {
                return null;
            }
            Instant now = Instant.now();
            return overdue
                    ? builder.and(builder.isNotNull(root.get("nextFollowUpAt")),
                            builder.lessThan(root.get("nextFollowUpAt"), now))
                    : builder.or(builder.isNull(root.get("nextFollowUpAt")),
                            builder.greaterThanOrEqualTo(root.get("nextFollowUpAt"), now));
        };
    }

    private Specification<Lead> taggedWith(List<Long> tagIds) {
        return (root, criteriaQuery, builder) -> {
            if (tagIds == null || tagIds.isEmpty()) {
                return null;
            }
            List<Long> leadIds = tagMapRepository.findLeadIdsByTags(tagIds);
            return leadIds.isEmpty() ? builder.disjunction() : root.get("id").in(leadIds);
        };
    }

    // ----------------------------------------------------------- mapping

    private LeadListItem toListItem(Lead lead) {
        LeadStatus status = statusRepository.findByIdAndDeletedAtIsNull(lead.getStatusId()).orElse(null);
        return new LeadListItem(lead.getId(), lead.getName(), lead.getPhone(),
                sourceName(lead.getSourceId()),
                lead.getStatusId(), status == null ? null : status.getName(),
                status == null ? null : status.getColor(),
                lead.getAssignedTo(), userName(lead.getAssignedTo()), lead.getCity(),
                lead.getLastContactedAt(), lead.getNextFollowUpAt(),
                lead.getNextFollowUpAt() != null && lead.getNextFollowUpAt().isBefore(Instant.now()),
                lead.getCreatedAt());
    }

    private LeadResponse toResponse(Lead lead) {
        LeadStatus status = statusRepository.findByIdAndDeletedAtIsNull(lead.getStatusId()).orElse(null);
        List<Long> tagIds = tagMapRepository.findTagIdsByLead(lead.getId());
        Map<Long, LeadTag> tags = tagIds.isEmpty() ? Map.of()
                : tagRepository.findAllById(tagIds).stream()
                        .collect(Collectors.toMap(LeadTag::getId, Function.identity()));

        List<TagResponse> tagResponses = tagIds.stream()
                .map(tags::get)
                .filter(Objects::nonNull)
                .map(tag -> new TagResponse(tag.getId(), tag.getName(), tag.getColor()))
                .toList();

        return new LeadResponse(lead.getId(), lead.getName(), lead.getPhone(), lead.getAltPhone(),
                lead.getEmail(), lead.getSourceId(), sourceName(lead.getSourceId()),
                lead.getStatusId(), status == null ? null : status.getName(),
                status == null ? null : status.getColor(),
                status == null ? null : status.getStageType().name(),
                lead.getAssignedTo(), userName(lead.getAssignedTo()), lead.getBranchId(), lead.getTeamId(),
                lead.getCity(), lead.getState(), lead.getPincode(), lead.getAddress(),
                lead.getRequirement(), lead.getBudget(), lead.getScore(),
                lead.getNextFollowUpAt(), lead.getLastContactedAt(), lead.getConvertedAt(),
                lead.getPatientId(), lead.getCustomerId(), lead.getLostReason(),
                tagResponses,
                customFieldService.loadValues(CustomFieldDef.EntityType.LEAD, lead.getId()),
                lead.getCreatedAt(), lead.getUpdatedAt());
    }

    private Map<String, Object> snapshot(Lead lead) {
        Map<String, Object> values = new HashMap<>();
        values.put("name", lead.getName());
        values.put("phone", lead.getPhone());
        values.put("email", lead.getEmail());
        values.put("statusId", lead.getStatusId());
        values.put("assignedTo", lead.getAssignedTo());
        values.put("city", lead.getCity());
        values.put("budget", lead.getBudget());
        return values;
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String sourceName(Long sourceId) {
        return sourceId == null ? null
                : sourceRepository.findByIdAndDeletedAtIsNull(sourceId).map(LeadSource::getName).orElse(null);
    }

    private String blankToNull(String value) {
        return Optional.ofNullable(value).map(String::trim).filter(text -> !text.isEmpty()).orElse(null);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
