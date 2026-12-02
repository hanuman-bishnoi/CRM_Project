package com.agency.crm.reports.service;

import com.agency.crm.auth.repository.RoleRepository;
import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.DuplicateException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.security.UserPrincipal;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.organization.repository.TeamRepository;
import com.agency.crm.reports.entity.SavedReport;
import com.agency.crm.reports.entity.SavedReport.Visibility;
import com.agency.crm.reports.repository.SavedReportRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SavedReportService {
    private static final String DAILY_MIS = "DAILY_MIS";
    private final SavedReportRepository saved;
    private final RoleRepository roles;
    private final TeamRepository teams;
    private final DailyMisService mis;
    private final OperationalReportService operational;
    private final ObjectMapper json;
    private final JdbcClient jdbc;

    public Page<SavedReport> list(Pageable page) {
        UserPrincipal caller = SecurityUtils.requireUser();
        Specification<SavedReport> visible = (root, query, cb) -> {
            var access = cb.or(cb.equal(root.get("ownerId"), caller.getId()),
                    cb.equal(root.get("visibility"), Visibility.ALL));
            if (caller.getRoleId() != null) {
                access = cb.or(access, cb.and(cb.equal(root.get("visibility"), Visibility.ROLE),
                        cb.equal(root.get("sharedRoleId"), caller.getRoleId())));
            }
            if (caller.getTeamId() != null) {
                access = cb.or(access, cb.and(cb.equal(root.get("visibility"), Visibility.TEAM),
                        cb.equal(root.get("sharedTeamId"), caller.getTeamId())));
            }
            return cb.and(cb.isNull(root.get("deletedAt")), access);
        };
        return saved.findAll(visible, page);
    }

    public SavedReport get(Long id) {
        UserPrincipal caller = SecurityUtils.requireUser();
        SavedReport report = require(id);
        if (caller.getId().equals(report.getOwnerId())) {
            return report;
        }
        boolean allowed = switch (report.getVisibility()) {
            case ALL -> true;
            case PRIVATE -> false;
            case ROLE -> report.getSharedRoleId() != null && report.getSharedRoleId().equals(caller.getRoleId());
            case TEAM -> report.getSharedTeamId() != null && report.getSharedTeamId().equals(caller.getTeamId());
        };
        if (!allowed) {
            throw new AccessDeniedDataScopeException();
        }
        return report;
    }

    @Transactional
    public SavedReport save(Long id, SaveRequest request) {
        UserPrincipal caller = SecurityUtils.requireUser();
        String type = request.reportType() == null ? DAILY_MIS
                : request.reportType().strip().replace('-', '_').toUpperCase(Locale.ROOT);
        requireReportPermission(type, caller);
        if (request.defaultReport()) {
            lockDefault(caller.getId());
        }
        SavedReport report = id == null ? new SavedReport() : requireOwned(id, caller);
        String name = request.name().strip();
        saved.findByOwnerIdAndNameIgnoreCaseAndDeletedAtIsNull(caller.getId(), name)
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> { throw new DuplicateException("A saved report already uses this name"); });

        Visibility visibility = request.visibility() == null ? Visibility.PRIVATE : request.visibility();
        validateVisibility(request, caller, visibility);
        report.setName(name);
        report.setDescription(request.description());
        report.setReportType(type);
        Filters filters = request.filters() == null ? new Filters(null, null, null, null, null, null, null, null)
                : request.filters();
        mis.resolveScope(filters.branchId(), filters.teamId());
        report.setFilters(json.valueToTree(filters));
        report.setOwnerId(caller.getId());
        report.setVisibility(visibility);
        report.setSharedRoleId(visibility == Visibility.ROLE ? request.sharedRoleId() : null);
        report.setSharedTeamId(visibility == Visibility.TEAM ? request.sharedTeamId() : null);
        if (request.defaultReport()) {
            var priorDefaults = saved.findByOwnerIdAndReportTypeAndDefaultReportTrueAndDeletedAtIsNull(
                    caller.getId(), type);
            priorDefaults.stream().filter(prior -> !prior.getId().equals(id))
                    .forEach(prior -> prior.setDefaultReport(false));
            saved.flush();
        }
        report.setDefaultReport(request.defaultReport());
        return saved.save(report);
    }

    @Transactional
    public void delete(Long id) {
        SavedReport report = requireOwned(id, SecurityUtils.requireUser());
        report.setDefaultReport(false);
        report.softDelete();
    }

    @Transactional
    public Object run(Long id) {
        SavedReport report = get(id);
        String type = report.getReportType();
        requireReportPermission(type, SecurityUtils.requireUser());
        Filters filters = json.convertValue(report.getFilters(), Filters.class);
        Object result = DAILY_MIS.equals(type)
                ? mis.report(filters.date(), filters.branchId(), filters.teamId())
                : operational.run(reportRoute(type), new OperationalReportService.Filters(filters.from(),
                        filters.through(), filters.branchId(), filters.teamId(), filters.agentId(),
                        filters.sourceId(), filters.statusId()));
        jdbc.sql("""
                update saved_reports set run_count = run_count + 1, last_run_at = now(), updated_at = now(),
                    version = version + 1
                where tenant_id = :tenant and id = :id and deleted_at is null
                """).param("tenant", TenantContext.require()).param("id", id).update();
        return result;
    }

    private void requireReportPermission(String type, UserPrincipal caller) {
        boolean daily = DAILY_MIS.equals(type);
        if (!daily && !operational.supports(reportRoute(type))) {
            throw new BusinessRuleException("UNSUPPORTED_SAVED_REPORT_TYPE", "Choose a report with an implemented data source");
        }
        if (!caller.hasPermission(daily ? "MIS_VIEW" : "REPORT_VIEW")) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private String reportRoute(String type) {
        return type.toLowerCase(Locale.ROOT).replace('_', '-');
    }

    private void validateVisibility(SaveRequest request, UserPrincipal caller, Visibility visibility) {
        if (visibility == Visibility.ALL && !caller.isAdmin()) {
            throw new AccessDeniedDataScopeException();
        }
        if (visibility == Visibility.ROLE) {
            Long roleId = request.sharedRoleId();
            if (roleId == null || roles.findByIdAndDeletedAtIsNull(roleId).isEmpty()) {
                throw new BusinessRuleException("SHARED_ROLE_REQUIRED", "Choose a role in this tenant");
            }
        }
        if (visibility == Visibility.TEAM) {
            Long teamId = request.sharedTeamId();
            var team = teamId == null ? null : teams.findByIdAndDeletedAtIsNull(teamId).orElse(null);
            if (team == null) {
                throw new BusinessRuleException("SHARED_TEAM_REQUIRED", "Choose a team in this tenant");
            }
            if (caller.getDataScope() != DataScope.ALL && !teamId.equals(caller.getTeamId())
                    && (caller.getDataScope() != DataScope.BRANCH || caller.getBranchId() == null
                    || !caller.getBranchId().equals(team.getBranchId()))) {
                throw new AccessDeniedDataScopeException();
            }
        }
    }

    private void lockDefault(Long ownerId) {
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm:saved-default:" + TenantContext.require() + ":" + ownerId)
                .query((row, index) -> true).single();
    }

    private SavedReport requireOwned(Long id, UserPrincipal caller) {
        SavedReport report = require(id);
        if (!caller.getId().equals(report.getOwnerId())) {
            throw new AccessDeniedDataScopeException();
        }
        return report;
    }

    private SavedReport require(Long id) {
        return saved.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> new NotFoundException("Saved report", id));
    }

    public record Filters(LocalDate date, @Positive Long branchId, @Positive Long teamId,
                          LocalDate from, LocalDate through, @Positive Long agentId,
                          @Positive Long sourceId, @Positive Long statusId) {}

    public record SaveRequest(@NotBlank @Size(max = 150) String name, @Size(max = 400) String description,
                              String reportType, @Valid Filters filters, Visibility visibility,
                              @Positive Long sharedRoleId, @Positive Long sharedTeamId, boolean defaultReport) {}
}
