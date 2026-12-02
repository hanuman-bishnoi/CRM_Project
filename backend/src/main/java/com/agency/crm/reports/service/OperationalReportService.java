package com.agency.crm.reports.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperationalReportService {
    private static final int ROW_LIMIT = 5000;

    private static final String CONTEXT = """
            with bounds as (
                select cast(:from as date)::timestamp at time zone :zone as start_at,
                       (cast(:through as date) + 1)::timestamp at time zone :zone as end_at
            ), actors as (
                select id from users where tenant_id = :tenant
                  and (:branch is null or branch_id = :branch)
                  and (:team is null or team_id = :team)
                  and (:owner is null or id = :owner)
                  and (:agent is null or id = :agent)
            ), visible_orders as (
                select o.* from orders o where o.tenant_id = :tenant and o.deleted_at is null
                  and (:branch is null or o.branch_id = :branch)
                  and (:team is null and :owner is null and :agent is null or o.assigned_to in (select id from actors))
            )
            """;

    private static final Map<String, String> REPORTS = Map.of(
            "lead-conversion", """
                select coalesce(s.name, 'Unspecified') as source, count(*) as leads,
                       count(*) filter (where l.converted_at is not null) as converted,
                       round(100.0 * count(*) filter (where l.converted_at is not null) / count(*), 2) as "conversionPercent"
                from leads l cross join bounds b
                left join lead_sources s on s.id = l.source_id and s.tenant_id = l.tenant_id
                where l.tenant_id = :tenant and l.deleted_at is null
                  and l.created_at >= b.start_at and l.created_at < b.end_at
                  and (:branch is null or l.branch_id = :branch)
                  and (:team is null or l.team_id = :team)
                  and (:owner is null and :agent is null or l.assigned_to in (select id from actors))
                  and (:source is null or l.source_id = :source)
                  and (:statusId is null or l.status_id = :statusId)
                group by s.id, s.name order by leads desc, source
                """,
            "telecaller-performance", """
                select u.id as "agentId", u.name as agent, count(*) as calls,
                       count(*) filter (where c.status = 'CONNECTED') as connected,
                       round(100.0 * count(*) filter (where c.status = 'CONNECTED') / count(*), 2) as "connectedPercent",
                       coalesce(sum(c.duration_sec) filter (where c.status = 'CONNECTED'), 0) as "talkSeconds"
                from call_logs c join users u on u.id = c.user_id and u.tenant_id = c.tenant_id cross join bounds b
                where c.tenant_id = :tenant and c.deleted_at is null and u.id in (select id from actors)
                  and c.started_at >= b.start_at and c.started_at < b.end_at
                group by u.id, u.name order by calls desc, u.id
                """,
            "sales-target", """
                select t.id, t.target_type as "targetType", t.user_id as "agentId", t.team_id as "teamId",
                       t.branch_id as "branchId", t.metric, t.period_start as "periodStart", t.period_end as "periodEnd",
                       t.target_value as target, t.achieved_value as achieved,
                       coalesce(round(t.achieved_value * 100 / nullif(t.target_value, 0), 2), 0) as "achievementPercent"
                from sales_targets t
                left join teams team on team.id = t.team_id and team.tenant_id = t.tenant_id
                where t.tenant_id = :tenant and t.deleted_at is null
                  and t.period_start <= :through and t.period_end >= :from
                  and ((t.target_type = 'USER' and t.user_id in (select id from actors))
                     or (:owner is null and :agent is null and t.target_type = 'TEAM'
                          and (:team is null or t.team_id = :team) and (:branch is null or team.branch_id = :branch))
                     or (:owner is null and :agent is null and :team is null and t.target_type = 'BRANCH'
                          and (:branch is null or t.branch_id = :branch)))
                order by t.period_start desc, t.id
                """,
            "attendance", """
                select e.id as "employeeId", e.employee_code as "employeeCode",
                       count(*) filter (where a.status in ('PRESENT','LATE','HALF_DAY')) as present,
                       count(*) filter (where a.status = 'ABSENT') as absent,
                       count(*) filter (where a.is_late or a.status = 'LATE') as late,
                       count(*) filter (where a.status = 'LEAVE') as "onLeave",
                       sum(a.work_minutes) as "workMinutes"
                from attendance a join employees e on e.id = a.employee_id and e.tenant_id = a.tenant_id
                where a.tenant_id = :tenant and a.deleted_at is null and a.attendance_date between :from and :through
                  and (:branch is null or e.branch_id = :branch)
                  and (:team is null and :owner is null and :agent is null or e.user_id in (select id from actors))
                group by e.id, e.employee_code order by e.employee_code, e.id
                """,
            "task-completion", """
                select u.id as "agentId", u.name as agent, count(*) as assigned,
                       count(*) filter (where t.status = 'DONE' and t.completed_at < b.end_at) as completed,
                       count(*) filter (where t.status = 'DONE' and t.completed_at < b.end_at
                            and (t.due_at is null or t.completed_at <= t.due_at)) as "completedOnTime"
                from tasks t join users u on u.id = t.assigned_to and u.tenant_id = t.tenant_id cross join bounds b
                where t.tenant_id = :tenant and t.deleted_at is null and t.assigned_to in (select id from actors)
                  and t.created_at >= b.start_at and t.created_at < b.end_at
                group by u.id, u.name order by assigned desc, u.id
                """,
            "gst-summary", """
                select i.invoice_date as day, count(*) as invoices, sum(i.taxable_value) as "taxableValue",
                       sum(i.cgst_total) as cgst, sum(i.sgst_total) as sgst, sum(i.igst_total) as igst,
                       sum(i.grand_total) as "grandTotal"
                from order_invoices i join visible_orders o on o.id = i.order_id
                where i.tenant_id = :tenant and i.deleted_at is null and i.status = 'ISSUED'
                  and i.invoice_date between :from and :through
                group by i.invoice_date order by i.invoice_date desc
                """,
            "sales-register", """
                select i.invoice_no as "invoiceNumber", i.invoice_date as day, o.order_no as "orderNumber",
                       i.taxable_value as "taxableValue", i.grand_total as total,
                       o.paid_amount as paid, o.due_amount as due, i.status
                from order_invoices i join visible_orders o on o.id = i.order_id
                where i.tenant_id = :tenant and i.deleted_at is null and i.invoice_date between :from and :through
                order by i.invoice_date desc, i.id desc
                """
    );

    private final JdbcClient jdbc;
    private final DailyMisService mis;
    private final DataScopeResolver scopes;
    private final TenantService tenants;

    public boolean supports(String type) {
        return REPORTS.containsKey(type);
    }

    public Report run(String type, Filters filters) {
        String sql = REPORTS.get(type);
        if (sql == null) {
            throw new NotFoundException("Report type " + type + " was not found");
        }
        long tenantId = TenantContext.require();
        String zone = tenants.getById(tenantId).getTimezone();
        LocalDate through = filters.through() == null ? LocalDate.now(ZoneId.of(zone)) : filters.through();
        LocalDate from = filters.from() == null ? through.minusDays(29) : filters.from();
        if (from.isAfter(through) || through.isAfter(from.plusDays(365))) {
            throw new BusinessRuleException("REPORT_DATE_RANGE", "Choose an ordered date range of up to 366 days");
        }
        if (filters.agentId() != null) {
            scopes.assertCanAccessOwner(filters.agentId());
        }
        var scope = mis.resolveScope(filters.branchId(), filters.teamId());
        List<Map<String, Object>> rows = jdbc.sql(CONTEXT + sql + " limit :limit")
                .param("tenant", tenantId).param("from", from).param("through", through).param("zone", zone)
                .param("branch", scope.branchId(), Types.BIGINT).param("team", scope.teamId(), Types.BIGINT)
                .param("owner", scope.ownerId(), Types.BIGINT).param("agent", filters.agentId(), Types.BIGINT)
                .param("source", filters.sourceId(), Types.BIGINT).param("statusId", filters.statusId(), Types.BIGINT)
                .param("limit", ROW_LIMIT + 1).query().listOfRows();
        if (rows.size() > ROW_LIMIT) {
            throw new BusinessRuleException("REPORT_ROW_LIMIT", "Choose a shorter date range or a more specific filter");
        }
        return new Report(type, from, through, rows);
    }

    public record Filters(LocalDate from, LocalDate through, Long branchId, Long teamId, Long agentId,
                          Long sourceId, Long statusId) {}

    public record Report(String type, LocalDate from, LocalDate through, List<Map<String, Object>> rows) {}
}
