package com.agency.crm.lead.service;

import com.agency.crm.auth.entity.User;
import com.agency.crm.auth.repository.UserRepository;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.redis.RedisKeys;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.entity.LeadAssignment;
import com.agency.crm.lead.repository.LeadActivityRepository;
import com.agency.crm.lead.repository.LeadAssignmentRepository;
import com.agency.crm.organization.entity.Team;
import com.agency.crm.organization.repository.TeamMemberRepository;
import com.agency.crm.organization.repository.TeamRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Lead assignment, including round-robin across a team.
 *
 * <p>The rotation pointer lives in Redis ({@code lead:rr:{teamId}}) and is
 * incremented atomically, so two simultaneous imports cannot hand the same agent
 * every lead.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class LeadAssignmentService {

    private final UserRepository userRepository;
    private final TeamRepository teamRepository;
    private final TeamMemberRepository teamMemberRepository;
    private final LeadAssignmentRepository assignmentRepository;
    private final LeadActivityRepository activityRepository;
    private final StringRedisTemplate redis;

    /**
     * Applies an assignment to a lead in memory and records history. The caller
     * saves the lead, so this works inside a bigger transaction (import, bulk).
     */
    @Transactional
    public void assign(Lead lead, Long toUserId, LeadAssignment.Method method, String reason) {
        User target = userRepository.findByIdAndDeletedAtIsNull(toUserId)
                .orElseThrow(() -> new BusinessRuleException("ASSIGNEE_NOT_FOUND",
                        "The selected user no longer exists"));
        if (target.getStatus() != User.Status.ACTIVE) {
            throw new BusinessRuleException("ASSIGNEE_INACTIVE",
                    target.getName() + " is not active and cannot take leads");
        }

        Long previous = lead.getAssignedTo();
        if (Objects.equals(previous, toUserId)) {
            return;
        }

        lead.setAssignedTo(toUserId);
        if (lead.getTeamId() == null) {
            lead.setTeamId(target.getTeamId());
        }
        if (lead.getBranchId() == null) {
            lead.setBranchId(target.getBranchId());
        }

        LeadAssignment history = new LeadAssignment();
        history.setLeadId(lead.getId());
        history.setFromUserId(previous);
        history.setToUserId(toUserId);
        history.setAssignedBy(SecurityUtils.currentUserId());
        history.setMethod(method);
        history.setReason(reason);
        assignmentRepository.save(history);

        LeadActivity activity = LeadActivity.of(lead.getId(), LeadActivity.ActivityType.ASSIGNED,
                "Assigned to " + target.getName(),
                reason == null || reason.isBlank() ? null : reason);
        activity.setRefType("USER");
        activity.setRefId(toUserId);
        activityRepository.save(activity);
    }

    /**
     * Next agent in the team's rotation. Returns empty when the team has no
     * active members, so callers can leave the lead unassigned rather than fail.
     */
    public Optional<Long> nextRoundRobinUser(Long teamId) {
        List<Long> memberIds = teamMemberRepository.findActiveMemberIds(teamId);
        List<Long> eligible = memberIds.stream()
                .map(userRepository::findByIdAndDeletedAtIsNull)
                .flatMap(Optional::stream)
                .filter(user -> user.getStatus() == User.Status.ACTIVE)
                .map(User::getId)
                .toList();

        if (eligible.isEmpty()) {
            log.warn("Round-robin requested for team {} but it has no active members", teamId);
            return Optional.empty();
        }

        Long tenantId = TenantContext.require();
        String key = RedisKeys.roundRobinPointer(tenantId, teamId);
        Long pointer = redis.opsForValue().increment(key);
        long index = pointer == null ? 0L : Math.abs(pointer - 1);
        return Optional.of(eligible.get((int) (index % eligible.size())));
    }

    /**
     * Picks the team to auto-assign from: the given team, else the single team
     * flagged for auto-assignment.
     */
    public Optional<Team> resolveAutoAssignTeam(Long preferredTeamId) {
        if (preferredTeamId != null) {
            return teamRepository.findByIdAndDeletedAtIsNull(preferredTeamId);
        }
        List<Team> candidates = teamRepository.findByAutoAssignEnabledTrueAndActiveTrueAndDeletedAtIsNull();
        return candidates.size() == 1 ? Optional.of(candidates.get(0)) : Optional.empty();
    }

    /** Auto-assigns a new lead when a team has round-robin switched on. */
    @Transactional
    public void autoAssign(Lead lead, Long preferredTeamId, boolean respectWorkingHours,
                           LocalTime workStart, LocalTime workEnd) {
        if (lead.getAssignedTo() != null) {
            return;
        }
        if (respectWorkingHours && !isWithinWorkingHours(workStart, workEnd)) {
            log.debug("Outside working hours; lead {} left unassigned for the next shift", lead.getId());
            return;
        }
        resolveAutoAssignTeam(preferredTeamId)
                .filter(Team::isAutoAssignEnabled)
                .flatMap(team -> nextRoundRobinUser(team.getId())
                        .map(userId -> new Object[]{team, userId}))
                .ifPresent(pair -> {
                    Team team = (Team) pair[0];
                    Long userId = (Long) pair[1];
                    lead.setTeamId(team.getId());
                    assign(lead, userId, LeadAssignment.Method.ROUND_ROBIN, "Auto-assigned (round-robin)");
                });
    }

    private boolean isWithinWorkingHours(LocalTime start, LocalTime end) {
        if (start == null || end == null) {
            return true;
        }
        LocalTime now = LocalTime.now();
        return !now.isBefore(start) && !now.isAfter(end);
    }

    public List<LeadAssignment> history(Long leadId) {
        return assignmentRepository.findByLeadIdAndDeletedAtIsNullOrderByAssignedAtDesc(leadId);
    }
}
