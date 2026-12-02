package com.agency.crm.sales.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.order.repository.OrderRepository;
import com.agency.crm.sales.dto.SalesDtos.CheckInRequest;
import com.agency.crm.sales.dto.SalesDtos.CheckOutRequest;
import com.agency.crm.sales.dto.SalesDtos.LeaderboardEntry;
import com.agency.crm.sales.dto.SalesDtos.MeetingRequest;
import com.agency.crm.sales.dto.SalesDtos.MeetingResponse;
import com.agency.crm.sales.dto.SalesDtos.PlanVisitRequest;
import com.agency.crm.sales.dto.SalesDtos.TargetRequest;
import com.agency.crm.sales.dto.SalesDtos.TargetResponse;
import com.agency.crm.sales.dto.SalesDtos.VisitResponse;
import com.agency.crm.sales.entity.Customer;
import com.agency.crm.sales.entity.Deal;
import com.agency.crm.sales.entity.FieldVisit;
import com.agency.crm.sales.entity.Meeting;
import com.agency.crm.sales.entity.SalesTarget;
import com.agency.crm.sales.repository.CustomerRepository;
import com.agency.crm.sales.repository.DealRepository;
import com.agency.crm.sales.repository.FieldVisitRepository;
import com.agency.crm.sales.repository.MeetingRepository;
import com.agency.crm.sales.repository.SalesTargetRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.telecaller.repository.CallLogRepository;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Field visits, meetings and sales targets (blueprint module 5).
 *
 * <p>Visits record location only at check-in and check-out. There is no
 * continuous tracking in V1.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class VisitMeetingTargetService {

    private final FieldVisitRepository visitRepository;
    private final MeetingRepository meetingRepository;
    private final SalesTargetRepository targetRepository;
    private final CustomerRepository customerRepository;
    private final DealRepository dealRepository;
    private final OrderRepository orderRepository;
    private final CallLogRepository callLogRepository;
    private final UserRepository userRepository;
    private final DataScopeResolver dataScopeResolver;
    private final AuditService auditService;
    private final ObjectMapper objectMapper;

    // --------------------------------------------------------------- visits

    @Transactional
    public VisitResponse plan(PlanVisitRequest request) {
        Long userId = request.userId() != null ? request.userId() : SecurityUtils.requireUserId();
        if (!userId.equals(SecurityUtils.currentUserId())) {
            dataScopeResolver.assertCanAccessOwner(userId);
        }
        if (request.customerId() == null && request.leadId() == null) {
            throw new BusinessRuleException("VISIT_TARGET_REQUIRED", "Pick a customer or a lead to visit");
        }
        FieldVisit visit = new FieldVisit();
        visit.setUserId(userId);
        visit.setCustomerId(request.customerId());
        visit.setLeadId(request.leadId());
        visit.setPurpose(request.purpose());
        visit.setPlannedAt(request.plannedAt());
        visit.setStatus(FieldVisit.Status.PLANNED);
        return toVisitResponse(visitRepository.save(visit));
    }

    @Transactional
    public VisitResponse checkIn(CheckInRequest request) {
        Long userId = SecurityUtils.requireUserId();

        visitRepository.findFirstByUserIdAndStatusAndDeletedAtIsNull(userId, FieldVisit.Status.CHECKED_IN)
                .ifPresent(open -> {
                    throw new BusinessRuleException("VISIT_ALREADY_OPEN",
                            "You are still checked in to another visit. Check out first.");
                });

        FieldVisit visit;
        if (request.visitId() != null) {
            visit = requireVisit(request.visitId());
            if (!visit.getUserId().equals(userId)) {
                throw new BusinessRuleException("NOT_YOUR_VISIT", "This visit belongs to someone else");
            }
            if (visit.getStatus() != FieldVisit.Status.PLANNED) {
                throw new BusinessRuleException("VISIT_NOT_PLANNED",
                        "Only a planned visit can be checked in to");
            }
        } else {
            if (request.customerId() == null && request.leadId() == null) {
                throw new BusinessRuleException("VISIT_TARGET_REQUIRED",
                        "Pick a customer or a lead to visit");
            }
            visit = new FieldVisit();
            visit.setUserId(userId);
            visit.setCustomerId(request.customerId());
            visit.setLeadId(request.leadId());
            visit.setPurpose(request.purpose());
        }

        // One-time location capture, not tracking.
        visit.setCheckInAt(Instant.now());
        visit.setCheckInLat(request.latitude());
        visit.setCheckInLng(request.longitude());
        visit.setCheckInAddress(request.address());
        visit.setCheckInSelfieFileId(request.selfieFileId());
        visit.setStatus(FieldVisit.Status.CHECKED_IN);
        return toVisitResponse(visitRepository.save(visit));
    }

    @Transactional
    public VisitResponse checkOut(Long visitId, CheckOutRequest request) {
        FieldVisit visit = requireVisit(visitId);
        if (!visit.getUserId().equals(SecurityUtils.requireUserId())) {
            throw new BusinessRuleException("NOT_YOUR_VISIT", "This visit belongs to someone else");
        }
        if (visit.getStatus() != FieldVisit.Status.CHECKED_IN) {
            throw new BusinessRuleException("NOT_CHECKED_IN", "You are not checked in to this visit");
        }

        Instant now = Instant.now();
        visit.setCheckOutAt(now);
        visit.setCheckOutLat(request.latitude());
        visit.setCheckOutLng(request.longitude());
        visit.setDurationMinutes((int) Duration.between(visit.getCheckInAt(), now).toMinutes());
        visit.setNotes(request.notes());
        if (request.outcome() != null && !request.outcome().isBlank()) {
            visit.setOutcome(FieldVisit.Outcome.valueOf(request.outcome().trim().toUpperCase()));
        }
        visit.setStatus(FieldVisit.Status.COMPLETED);

        FieldVisit saved = visitRepository.save(visit);
        auditService.record("FieldVisit", visitId, AuditLog.Action.UPDATE,
                "Visit completed after " + saved.getDurationMinutes() + " minutes");
        return toVisitResponse(saved);
    }

    @Transactional
    public void cancelVisit(Long visitId) {
        FieldVisit visit = requireVisit(visitId);
        dataScopeResolver.assertCanAccessOwner(visit.getUserId());
        if (visit.getStatus() == FieldVisit.Status.COMPLETED) {
            throw new BusinessRuleException("VISIT_COMPLETED", "A completed visit cannot be cancelled");
        }
        visit.setStatus(FieldVisit.Status.CANCELLED);
        visitRepository.save(visit);
    }

    public Page<VisitResponse> visits(String status, Pageable pageable) {
        List<Long> users = dataScopeResolver.visibleUserIds().orElse(null);
        FieldVisit.Status parsed = status == null || status.isBlank() ? null
                : FieldVisit.Status.valueOf(status.trim().toUpperCase());
        return visitRepository.search(users, parsed, pageable).map(this::toVisitResponse);
    }

    public java.util.Optional<VisitResponse> currentVisit() {
        return visitRepository.findFirstByUserIdAndStatusAndDeletedAtIsNull(
                        SecurityUtils.requireUserId(), FieldVisit.Status.CHECKED_IN)
                .map(this::toVisitResponse);
    }

    public long visitsToday(Long userId) {
        ZoneId zone = ZoneId.systemDefault();
        Instant start = LocalDate.now(zone).atStartOfDay(zone).toInstant();
        Instant end = LocalDate.now(zone).plusDays(1).atStartOfDay(zone).toInstant();
        return visitRepository.countCompletedBetween(userId, start, end, FieldVisit.Status.COMPLETED);
    }

    // ------------------------------------------------------------- meetings

    @Transactional
    public MeetingResponse createMeeting(MeetingRequest request) {
        validateMeetingTimes(request.startsAt(), request.endsAt());
        Long organizer = SecurityUtils.requireUserId();

        if (meetingRepository.countOverlapping(organizer, request.startsAt(), request.endsAt(),
                null, Meeting.Status.SCHEDULED) > 0) {
            throw new BusinessRuleException("MEETING_CLASH",
                    "You already have a meeting during this time");
        }

        Meeting meeting = new Meeting();
        meeting.setOrganizerId(organizer);
        applyMeeting(meeting, request);
        return toMeetingResponse(meetingRepository.save(meeting));
    }

    @Transactional
    public MeetingResponse updateMeeting(Long id, MeetingRequest request) {
        Meeting meeting = requireMeeting(id);
        assertOrganizer(meeting);
        validateMeetingTimes(request.startsAt(), request.endsAt());

        if (meetingRepository.countOverlapping(meeting.getOrganizerId(), request.startsAt(),
                request.endsAt(), id, Meeting.Status.SCHEDULED) > 0) {
            throw new BusinessRuleException("MEETING_CLASH",
                    "You already have a meeting during this time");
        }
        applyMeeting(meeting, request);
        return toMeetingResponse(meetingRepository.save(meeting));
    }

    @Transactional
    public MeetingResponse completeMeeting(Long id, String minutes) {
        Meeting meeting = requireMeeting(id);
        assertOrganizer(meeting);
        meeting.setStatus(Meeting.Status.COMPLETED);
        meeting.setMinutes(minutes);
        return toMeetingResponse(meetingRepository.save(meeting));
    }

    @Transactional
    public MeetingResponse cancelMeeting(Long id) {
        Meeting meeting = requireMeeting(id);
        assertOrganizer(meeting);
        meeting.setStatus(Meeting.Status.CANCELLED);
        return toMeetingResponse(meetingRepository.save(meeting));
    }

    public List<MeetingResponse> calendar(Instant from, Instant to) {
        List<Long> organizers = dataScopeResolver.visibleUserIds().orElse(null);
        return meetingRepository.findInRange(from, to, organizers).stream()
                .map(this::toMeetingResponse).toList();
    }

    private void applyMeeting(Meeting meeting, MeetingRequest request) {
        meeting.setTitle(request.title().trim());
        meeting.setMeetingType(request.meetingType() == null || request.meetingType().isBlank()
                ? Meeting.MeetingType.IN_PERSON
                : Meeting.MeetingType.valueOf(request.meetingType().trim().toUpperCase()));
        meeting.setCustomerId(request.customerId());
        meeting.setLeadId(request.leadId());
        meeting.setDealId(request.dealId());
        meeting.setParticipants(writeJson(request.participantIds()));
        meeting.setLocation(request.location());
        meeting.setStartsAt(request.startsAt());
        meeting.setEndsAt(request.endsAt());
        meeting.setAgenda(request.agenda());
    }

    private void validateMeetingTimes(Instant starts, Instant ends) {
        if (!ends.isAfter(starts)) {
            throw new BusinessRuleException("INVALID_TIMES", "A meeting must end after it starts");
        }
        if (Duration.between(starts, ends).toHours() > 12) {
            throw new BusinessRuleException("MEETING_TOO_LONG", "A meeting cannot run longer than 12 hours");
        }
    }

    private void assertOrganizer(Meeting meeting) {
        if (!meeting.getOrganizerId().equals(SecurityUtils.currentUserId())) {
            dataScopeResolver.assertCanAccessOwner(meeting.getOrganizerId());
        }
    }

    // -------------------------------------------------------------- targets

    @Transactional
    public TargetResponse saveTarget(Long id, TargetRequest request) {
        if (request.periodEnd().isBefore(request.periodStart())) {
            throw new BusinessRuleException("INVALID_PERIOD", "Period end cannot be before the start");
        }
        SalesTarget.TargetType type = SalesTarget.TargetType.valueOf(request.targetType().trim().toUpperCase());
        switch (type) {
            case USER -> requireOwner(request.userId(), "a user");
            case TEAM -> requireOwner(request.teamId(), "a team");
            case BRANCH -> requireOwner(request.branchId(), "a branch");
        }
        if (request.userId() != null) {
            dataScopeResolver.assertCanAccessOwner(request.userId());
        }

        SalesTarget target = id == null ? new SalesTarget()
                : targetRepository.findByIdAndDeletedAtIsNull(id)
                        .orElseThrow(() -> new NotFoundException("Target", id));
        target.setTargetType(type);
        target.setUserId(request.userId());
        target.setTeamId(request.teamId());
        target.setBranchId(request.branchId());
        target.setMetric(SalesTarget.Metric.valueOf(request.metric().trim().toUpperCase()));
        target.setPeriodType(SalesTarget.PeriodType.valueOf(request.periodType().trim().toUpperCase()));
        target.setPeriodStart(request.periodStart());
        target.setPeriodEnd(request.periodEnd());
        target.setTargetValue(request.targetValue());

        SalesTarget saved = targetRepository.save(target);
        refreshAchievement(saved);
        return toTargetResponse(targetRepository.save(saved));
    }

    @Transactional
    public void deleteTarget(Long id) {
        SalesTarget target = targetRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Target", id));
        target.softDelete();
        targetRepository.save(target);
    }

    public List<TargetResponse> targets(LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? start.plusMonths(1).minusDays(1) : to;
        List<Long> users = dataScopeResolver.visibleUserIds().orElse(null);
        return targetRepository.findOverlapping(start, end, users).stream()
                .map(this::toTargetResponse).toList();
    }

    /** Ranked achievement for one metric and period (blueprint screen SL-21). */
    public List<LeaderboardEntry> leaderboard(String metric, LocalDate from, LocalDate to) {
        LocalDate start = from == null ? LocalDate.now().withDayOfMonth(1) : from;
        LocalDate end = to == null ? start.plusMonths(1).minusDays(1) : to;
        SalesTarget.Metric parsed = SalesTarget.Metric.valueOf(metric.trim().toUpperCase());

        List<LeaderboardEntry> unranked = new ArrayList<>();
        for (SalesTarget target : targetRepository.findOverlapping(start, end,
                dataScopeResolver.visibleUserIds().orElse(null))) {
            if (target.getMetric() != parsed || target.getUserId() == null) {
                continue;
            }
            unranked.add(new LeaderboardEntry(target.getUserId(), userName(target.getUserId()),
                    target.getTargetValue(), target.getAchievedValue(),
                    target.achievementPercent(), 0));
        }
        unranked.sort(Comparator.comparing(LeaderboardEntry::percent).reversed());

        List<LeaderboardEntry> ranked = new ArrayList<>();
        for (int index = 0; index < unranked.size(); index++) {
            LeaderboardEntry entry = unranked.get(index);
            ranked.add(new LeaderboardEntry(entry.userId(), entry.userName(), entry.target(),
                    entry.achieved(), entry.percent(), index + 1));
        }
        return ranked;
    }

    /** Nightly job: recompute achievement for every target active today. */
    @Transactional
    public int refreshActiveTargets() {
        List<SalesTarget> active = targetRepository.findActiveOn(LocalDate.now());
        active.forEach(target -> {
            refreshAchievement(target);
            targetRepository.save(target);
        });
        return active.size();
    }

    private void refreshAchievement(SalesTarget target) {
        ZoneId zone = ZoneId.systemDefault();
        Instant from = target.getPeriodStart().atStartOfDay(zone).toInstant();
        Instant to = target.getPeriodEnd().plusDays(1).atStartOfDay(zone).toInstant();
        List<Long> owners = target.getUserId() == null ? null : List.of(target.getUserId());

        BigDecimal achieved = switch (target.getMetric()) {
            case REVENUE -> owners == null
                    ? orderRepository.sumValueBetween(from, to)
                    : orderRepository.sumValueByUserBetween(target.getUserId(), from, to,
                            com.agency.crm.order.entity.Order.Status.CANCELLED);
            case ORDERS -> BigDecimal.valueOf(owners == null
                    ? orderRepository.countCreatedBetween(from, to)
                    : orderRepository.countCreatedByUserBetween(target.getUserId(), from, to));
            case DEALS_WON -> BigDecimal.valueOf(dealRepository.countWonBetween(from, to, owners,
                    Deal.Status.WON));
            case CALLS -> BigDecimal.valueOf(owners == null ? 0
                    : callLogRepository.countByUserBetween(target.getUserId(), from, to));
            case LEADS_CONVERTED -> BigDecimal.ZERO;
        };
        target.setAchievedValue(achieved == null ? BigDecimal.ZERO : achieved);
    }

    private void requireOwner(Long ownerId, String what) {
        if (ownerId == null) {
            throw new BusinessRuleException("TARGET_OWNER_REQUIRED", "Pick " + what + " for this target");
        }
    }

    // -------------------------------------------------------------- mapping

    private FieldVisit requireVisit(Long id) {
        return visitRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Visit", id));
    }

    private Meeting requireMeeting(Long id) {
        return meetingRepository.findByIdAndDeletedAtIsNull(id)
                .orElseThrow(() -> new NotFoundException("Meeting", id));
    }

    private VisitResponse toVisitResponse(FieldVisit visit) {
        String customerName = visit.getCustomerId() == null ? null
                : customerRepository.findByIdAndDeletedAtIsNull(visit.getCustomerId())
                        .map(Customer::getName).orElse(null);
        return new VisitResponse(visit.getId(), visit.getUserId(), userName(visit.getUserId()),
                visit.getCustomerId(), customerName, visit.getLeadId(), visit.getPurpose(),
                visit.getPlannedAt(), visit.getCheckInAt(), visit.getCheckInLat(),
                visit.getCheckInLng(), visit.getCheckInAddress(), visit.getCheckOutAt(),
                visit.getDurationMinutes(),
                visit.getOutcome() == null ? null : visit.getOutcome().name(), visit.getNotes(),
                visit.getStatus().name());
    }

    private MeetingResponse toMeetingResponse(Meeting meeting) {
        return new MeetingResponse(meeting.getId(), meeting.getTitle(), meeting.getMeetingType().name(),
                meeting.getCustomerId(), meeting.getLeadId(), meeting.getDealId(),
                meeting.getOrganizerId(), userName(meeting.getOrganizerId()),
                readLongs(meeting.getParticipants()), meeting.getLocation(), meeting.getStartsAt(),
                meeting.getEndsAt(), meeting.getAgenda(), meeting.getMinutes(),
                meeting.getStatus().name());
    }

    private TargetResponse toTargetResponse(SalesTarget target) {
        return new TargetResponse(target.getId(), target.getTargetType().name(), target.getUserId(),
                userName(target.getUserId()), target.getTeamId(), target.getBranchId(),
                target.getMetric().name(), target.getPeriodType().name(), target.getPeriodStart(),
                target.getPeriodEnd(), target.getTargetValue(), target.getAchievedValue(),
                target.achievementPercent());
    }

    private String userName(Long userId) {
        return userId == null ? null
                : userRepository.findByIdAndDeletedAtIsNull(userId).map(User::getName).orElse(null);
    }

    private String writeJson(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception ex) {
            return null;
        }
    }

    private List<Long> readLongs(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Long>>() {
            });
        } catch (Exception ex) {
            return List.of();
        }
    }
}
