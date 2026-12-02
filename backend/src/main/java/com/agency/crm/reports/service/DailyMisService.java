package com.agency.crm.reports.service;

import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.organization.repository.BranchRepository;
import com.agency.crm.organization.repository.TeamRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

@Service
@RequiredArgsConstructor
@Slf4j
public class DailyMisService {
    private static final Duration CACHE_TTL = Duration.ofMinutes(5);
    private final JdbcClient jdbc;
    private final TenantService tenants;
    private final BranchRepository branches;
    private final TeamRepository teams;
    private final ObjectMapper json;
    private final StringRedisTemplate redis;

    @Transactional(readOnly = true)
    public Report report(LocalDate date, Long branchId, Long teamId) {
        long tenantId = TenantContext.require();
        String zone = tenants.getById(tenantId).getTimezone();
        LocalDate today = LocalDate.now(ZoneId.of(zone));
        LocalDate day = date == null ? today : date;
        if (day.isAfter(today)) {
            throw new BusinessRuleException("MIS_FUTURE_DATE", "Choose today or a past date");
        }
        Scope scope = resolveScope(branchId, teamId);
        if (day.isBefore(today)) {
            return scoped("""
                    select data::text, generated_at from daily_mis_snapshots
                    where tenant_id = :tenant and snapshot_date = :day
                      and branch_id is not distinct from :branch
                      and team_id is not distinct from :team
                      and owner_id is not distinct from :owner and is_final and deleted_at is null
                    """, tenantId, day, scope)
                    .query((row, index) -> new Report(day, scope.branchId(), scope.teamId(), true,
                            row.getTimestamp("generated_at").toInstant(), parse(row.getString("data"))))
                    .optional().orElseThrow(() -> new NotFoundException("No final MIS snapshot exists for " + day));
        }

        String key = "crm:mis:" + tenantId + ":" + day + ":" + scope.branchId()
                + ":" + scope.teamId() + ":" + scope.ownerId();
        String data = null;
        try {
            data = redis.opsForValue().get(key);
        } catch (DataAccessException ex) {
            log.debug("MIS cache lookup failed for tenant {}", tenantId);
        }
        if (data == null) {
            data = scoped("select crm_daily_mis(:tenant, :day, :zone, :branch, :team, :owner)::text",
                    tenantId, day, scope).param("zone", zone).query(String.class).single();
            try {
                redis.opsForValue().set(key, data, CACHE_TTL);
            } catch (DataAccessException ex) {
                log.debug("MIS cache write failed for tenant {}", tenantId);
            }
        }
        return new Report(day, scope.branchId(), scope.teamId(), false, null, parse(data));
    }

    @Transactional
    public int snapshot(LocalDate date) {
        long tenantId = TenantContext.require();
        String zone = tenants.getById(tenantId).getTimezone();
        return jdbc.sql("""
                with scopes(branch_id, team_id, owner_id) as (
                    select null::bigint, null::bigint, null::bigint
                    union all select id, null, null from branches where tenant_id = :tenant and deleted_at is null
                    union all select null, id, null from teams where tenant_id = :tenant and deleted_at is null
                    union all select branch_id, id, null from teams
                        where tenant_id = :tenant and deleted_at is null and branch_id is not null
                    union all select null, null, id from users
                        where tenant_id = :tenant and deleted_at is null and status = 'ACTIVE'
                )
                insert into daily_mis_snapshots (tenant_id, snapshot_date, branch_id, team_id, owner_id, data)
                select :tenant, :day, s.branch_id, s.team_id, s.owner_id,
                       crm_daily_mis(:tenant, :day, :zone, s.branch_id, s.team_id, s.owner_id)
                from scopes s
                where not exists (select 1 from daily_mis_snapshots m
                    where m.tenant_id = :tenant and m.snapshot_date = :day
                      and m.branch_id is not distinct from s.branch_id
                      and m.team_id is not distinct from s.team_id
                      and m.owner_id is not distinct from s.owner_id)
                on conflict do nothing
                """).param("tenant", tenantId).param("day", date).param("zone", zone).update();
    }

    Scope resolveScope(Long branchId, Long teamId) {
        var user = SecurityUtils.requireUser();
        Long requiredBranch = null;
        Long requiredTeam = null;
        Long owner = null;
        switch (user.getDataScope()) {
            case BRANCH -> {
                requiredBranch = user.getBranchId();
                if (requiredBranch == null) {
                    owner = user.getId();
                }
            }
            case TEAM -> {
                requiredTeam = user.getTeamId();
                if (requiredTeam == null) {
                    owner = user.getId();
                }
            }
            case OWN -> owner = user.getId();
            case ALL -> { }
        }
        if (owner != null && (branchId != null || teamId != null)
                || requiredBranch != null && branchId != null && !requiredBranch.equals(branchId)
                || requiredTeam != null && teamId != null && !requiredTeam.equals(teamId)) {
            throw new AccessDeniedDataScopeException();
        }
        Long branch = requiredBranch == null ? branchId : requiredBranch;
        Long team = requiredTeam == null ? teamId : requiredTeam;

        if (branch != null && branches.findByIdAndDeletedAtIsNull(branch).isEmpty()) {
            throw new NotFoundException("Branch", branch);
        }
        if (team != null) {
            var selected = teams.findByIdAndDeletedAtIsNull(team).orElseThrow(() -> new NotFoundException("Team", team));
            if (branch != null && !branch.equals(selected.getBranchId())) {
                throw new AccessDeniedDataScopeException();
            }
        }
        return new Scope(branch, team, owner);
    }

    private JdbcClient.StatementSpec scoped(String sql, long tenantId, LocalDate date, Scope scope) {
        return jdbc.sql(sql).param("tenant", tenantId).param("day", date)
                .param("branch", scope.branchId(), Types.BIGINT)
                .param("team", scope.teamId(), Types.BIGINT)
                .param("owner", scope.ownerId(), Types.BIGINT);
    }

    private JsonNode parse(String data) {
        try {
            return json.readTree(data);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Stored MIS data is invalid", ex);
        }
    }

    record Scope(Long branchId, Long teamId, Long ownerId) {}

    public record Report(LocalDate date, Long branchId, Long teamId, boolean snapshot, Instant generatedAt,
                         JsonNode metrics) {}
}
