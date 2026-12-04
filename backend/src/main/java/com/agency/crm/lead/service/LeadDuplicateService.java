package com.agency.crm.lead.service;

import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.DataScopeResolver;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.lead.entity.Lead;
import com.agency.crm.lead.entity.LeadActivity;
import com.agency.crm.lead.repository.LeadActivityRepository;
import com.agency.crm.lead.repository.LeadRepository;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class LeadDuplicateService {
    private static final String MATCH = """
            (a.phone in (b.phone, b.alt_phone)
                or a.alt_phone in (b.phone, b.alt_phone)
                or (a.email is not null and a.email <> '' and lower(a.email) = lower(b.email)))
            """;
    private static final List<String> LINKED_TABLES = List.of("lead_notes", "lead_assignments", "lead_activities",
            "call_logs", "follow_ups", "orders", "patients", "customers", "deals", "field_visits", "meetings", "campaign_leads");

    private final JdbcClient jdbc;
    private final LeadRepository leads;
    private final LeadActivityRepository activities;
    private final DataScopeResolver scopes;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public List<Pair> list(long afterLeft, long afterRight, int limit) {
        var caller = SecurityUtils.requireUser();
        var owners = scopes.visibleUserIds(caller);
        return sql("""
                select a.id as left_id, a.name as left_name, a.phone as left_phone, a.email as left_email,
                       b.id as right_id, b.name as right_name, b.phone as right_phone, b.email as right_email
                from leads a join leads b on a.tenant_id = b.tenant_id and a.id < b.id
                where a.tenant_id = :tenant and a.deleted_at is null and b.deleted_at is null
                  and (a.id, b.id) > (:afterLeft, :afterRight) and %s
                  and (:all or ((a.assigned_to in (:owners) or (:unassigned and a.assigned_to is null))
                            and (b.assigned_to in (:owners) or (:unassigned and b.assigned_to is null))))
                  and not exists (select 1 from lead_kept_duplicate_pairs k
                      where k.tenant_id = a.tenant_id and k.left_id = a.id and k.right_id = b.id)
                order by a.id, b.id limit :limit
                """.formatted(MATCH)).param("afterLeft", afterLeft).param("afterRight", afterRight)
                .param("all", owners.isEmpty()).param("owners", owners.orElseGet(() -> List.of(caller.getId())))
                .param("unassigned", caller.getDataScope() != DataScope.OWN).param("limit", limit)
                .query(Pair.class).list();
    }

    @Transactional
    public void keepBoth(long first, long second) {
        lockedMatch(first, second);
        recordKept(first, second);
        audit.record("Lead", first, AuditLog.Action.UPDATE, "Kept duplicate lead " + second + " as a separate record");
    }

    void recordKept(long first, long second) {
        sql("""
                insert into lead_kept_duplicate_pairs (tenant_id, left_id, right_id, reviewed_by)
                values (:tenant, :left, :right, :reviewer) on conflict do nothing
                """).param("left", Math.min(first, second)).param("right", Math.max(first, second))
                .param("reviewer", SecurityUtils.requireUserId()).update();
    }

    @Transactional
    public void merge(long keepId, long sourceId) {
        List<Lead> pair = lockedMatch(keepId, sourceId);
        Lead keep = pair.get(0).getId().equals(keepId) ? pair.get(0) : pair.get(1);
        Lead source = pair.get(0).getId().equals(sourceId) ? pair.get(0) : pair.get(1);
        if (!Objects.equals(keep.getAssignedTo(), source.getAssignedTo())) {
            throw new BusinessRuleException("MERGE_OWNERS_DIFFER", "Assign both leads to the same owner before merging");
        }
        if (conflict(keep.getPatientId(), source.getPatientId()) || conflict(keep.getCustomerId(), source.getCustomerId())) {
            throw new BusinessRuleException("MERGE_CONVERTED_CONFLICT", "These leads belong to different patient or customer records");
        }
        if (linkSql("""
                select exists(select 1 from campaign_leads a join campaign_leads b
                  on a.tenant_id = b.tenant_id and a.campaign_id = b.campaign_id
                  where a.tenant_id = :tenant and a.lead_id = :keep and b.lead_id = :source)
                  or (select count(*) from chat_rooms where tenant_id = :tenant
                      and entity_type = 'LEAD' and entity_id in (:keep, :source) and deleted_at is null) > 1
                """, keepId, sourceId).query(Boolean.class).single()) {
            throw new BusinessRuleException("MERGE_LINK_CONFLICT", "Both leads share a campaign or have separate active chat rooms");
        }

        for (String table : LINKED_TABLES) {
            linkSql("update " + table + " set lead_id = :keep where tenant_id = :tenant and lead_id = :source",
                    keepId, sourceId).update();
        }
        for (String table : List.of("tasks", "file_uploads", "message_logs")) {
            linkSql("update " + table + " set ref_id = :keep where tenant_id = :tenant and ref_type = 'LEAD' and ref_id = :source",
                    keepId, sourceId).update();
        }
        linkSql("update message_logs set recipient_id = :keep where tenant_id = :tenant and recipient_type = 'LEAD' and recipient_id = :source",
                keepId, sourceId).update();
        linkSql("update chat_rooms set entity_id = :keep where tenant_id = :tenant and entity_type = 'LEAD' and entity_id = :source and deleted_at is null",
                keepId, sourceId).update();
        linkSql("""
                insert into lead_tag_map (tenant_id, lead_id, tag_id, created_by)
                select tenant_id, :keep, tag_id, created_by from lead_tag_map
                where tenant_id = :tenant and lead_id = :source and deleted_at is null
                on conflict (lead_id, tag_id) do update set deleted_at = null
                """, keepId, sourceId).update();
        linkSql("""
                update custom_field_values v set entity_id = :keep
                where v.tenant_id = :tenant and v.entity_type = 'LEAD' and v.entity_id = :source and v.deleted_at is null
                  and not exists (select 1 from custom_field_values k where k.tenant_id = :tenant
                    and k.entity_type = 'LEAD' and k.entity_id = :keep and k.field_id = v.field_id)
                """, keepId, sourceId).update();

        if (keep.getEmail() == null) keep.setEmail(source.getEmail());
        if (keep.getAltPhone() == null && !keep.getPhone().equals(source.getPhone())) keep.setAltPhone(source.getPhone());
        if (keep.getPatientId() == null) keep.setPatientId(source.getPatientId());
        if (keep.getCustomerId() == null) keep.setCustomerId(source.getCustomerId());
        if (keep.getConvertedAt() == null) keep.setConvertedAt(source.getConvertedAt());
        if (keep.getNextFollowUpAt() == null || source.getNextFollowUpAt() != null
                && source.getNextFollowUpAt().isBefore(keep.getNextFollowUpAt())) keep.setNextFollowUpAt(source.getNextFollowUpAt());
        Instant last = source.getLastContactedAt();
        if (last != null && (keep.getLastContactedAt() == null || last.isAfter(keep.getLastContactedAt()))) keep.setLastContactedAt(last);
        source.setMergedIntoId(keepId);
        source.softDelete();
        activities.save(LeadActivity.of(keepId, LeadActivity.ActivityType.MERGED, "Duplicate lead merged", "Archived lead " + sourceId));
        audit.record("Lead", keepId, AuditLog.Action.UPDATE, "Merged duplicate lead " + sourceId);
    }

    private List<Lead> lockedMatch(long first, long second) {
        if (first == second) throw new BusinessRuleException("NOT_A_DUPLICATE_PAIR", "Select two different leads");
        List<Lead> pair = leads.lockActiveLeads(List.of(first, second));
        if (pair.size() != 2) throw new NotFoundException("One of the selected leads is unavailable");
        pair.forEach(lead -> scopes.assertCanAccessOwner(lead.getAssignedTo()));
        if (!sql("""
                select %s from leads a join leads b on a.tenant_id = b.tenant_id
                where a.tenant_id = :tenant and a.id = :first and b.id = :second
                """.formatted(MATCH)).param("first", first).param("second", second)
                .query(Boolean.class).optional().orElse(false)) {
            throw new BusinessRuleException("NOT_A_DUPLICATE_PAIR", "The leads no longer have matching contact details");
        }
        return pair;
    }

    private boolean conflict(Long first, Long second) {
        return first != null && second != null && !first.equals(second);
    }

    private JdbcClient.StatementSpec linkSql(String statement, long keep, long source) {
        return sql(statement).param("keep", keep).param("source", source);
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    public record Pair(long leftId, String leftName, String leftPhone, String leftEmail,
                       long rightId, String rightName, String rightPhone, String rightEmail) {}
}
