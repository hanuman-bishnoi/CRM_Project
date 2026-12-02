package com.agency.crm.workplace.service;

import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.common.tenant.TenantService;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.entity.FileUpload;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PolicyService {
    private static final String COLUMNS = """
            p.id, p.title, p.policy_code, p.version, p.category, p.summary, p.body, p.file_id,
            p.is_mandatory as mandatory, p.show_popup_on_login, p.applies_to_role_id, p.applies_to_branch_id,
            p.effective_from, p.published_at, p.superseded_by_id, p.status
            """;
    private static final String CURRENT = """
            p.tenant_id = :tenant and p.status = 'PUBLISHED' and p.effective_from <= :today and p.deleted_at is null
              and not exists (select 1 from policies newer where newer.tenant_id = :tenant
                  and newer.policy_code = p.policy_code and newer.status = 'PUBLISHED' and newer.deleted_at is null
                  and newer.effective_from <= :today
                  and (newer.effective_from, newer.published_at, newer.id) > (p.effective_from, p.published_at, p.id))
            """;
    private static final String AUDIENCE = """
            and (p.applies_to_role_id is null or p.applies_to_role_id = :role)
            and (p.applies_to_branch_id is null or p.applies_to_branch_id = :branch)
            """;

    private final JdbcClient jdbc;
    private final TenantService tenants;
    private final AuditService audit;
    private final FileService files;

    public List<PolicyView> feed(boolean pendingOnly, int page, int size) {
        String pending = pendingOnly ? " and p.is_mandatory and ack.id is null" : "";
        return caller("""
                select %s, ack.acknowledged_at
                from policies p
                left join policy_acknowledgements ack on ack.tenant_id = p.tenant_id and ack.policy_id = p.id
                    and ack.policy_version = p.version and ack.user_id = :user and ack.deleted_at is null
                where %s %s %s
                order by p.is_mandatory desc, p.effective_from desc, p.id desc limit :size offset :offset
                """.formatted(COLUMNS, CURRENT, AUDIENCE, pending))
                .param("size", size).param("offset", (long) page * size).query(PolicyView.class).list();
    }

    public List<PolicyView> versions(String code) {
        requireEditor();
        return sql("select " + COLUMNS + ", null::timestamptz as acknowledged_at from policies p "
                + "where p.tenant_id = :tenant and p.policy_code = :code and p.deleted_at is null "
                + "order by p.id desc").param("code", code).query(PolicyView.class).list();
    }

    @Transactional
    public PolicyView create(PolicyRequest request) {
        requireEditor();
        if (request.fileId() != null && files.getMetadata(request.fileId()).getCategory() != FileUpload.Category.POLICY) {
            throw new BusinessRuleException("POLICY_FILE_CATEGORY", "Choose a policy document");
        }
        if ((request.body() == null || request.body().isBlank()) && request.fileId() == null) {
            throw new BusinessRuleException("POLICY_CONTENT_REQUIRED", "Enter policy text or select a policy document");
        }
        validateAudience(request.appliesToRoleId(), request.appliesToBranchId());
        long id = sql("""
                insert into policies (tenant_id, title, policy_code, version, category, summary, body,
                    file_id, is_mandatory, show_popup_on_login, applies_to_role_id, applies_to_branch_id, effective_from, created_by)
                values (:tenant, :title, :code, :version, :category, :summary, :body, :file,
                    :mandatory, :popup, :role, :branch, :effective, :user)
                returning id
                """).param("title", request.title().strip())
                .param("code", request.policyCode().strip().toUpperCase(java.util.Locale.ROOT))
                .param("version", request.version().strip())
                .param("category", request.category() == null ? "HR" : request.category().name())
                .param("summary", request.summary()).param("body", request.body())
                .param("file", request.fileId(), Types.BIGINT).param("mandatory", request.mandatory())
                .param("popup", request.showPopupOnLogin()).param("role", request.appliesToRoleId(), Types.BIGINT)
                .param("branch", request.appliesToBranchId(), Types.BIGINT)
                .param("effective", request.effectiveFrom(), Types.DATE).param("user", SecurityUtils.requireUserId())
                .query(Long.class).single();
        audit.record("Policy", id, AuditLog.Action.CREATE, "Created policy version");
        return adminView(id);
    }

    @Transactional
    public PolicyView publish(Long id) {
        requireEditor();
        PolicyView draft = adminView(id);
        long user = SecurityUtils.requireUserId();
        if (!"DRAFT".equals(draft.status())) {
            throw new BusinessRuleException("POLICY_NOT_DRAFT", "Only draft versions can be published");
        }
        LocalDate effective = draft.effectiveFrom() == null ? today() : draft.effectiveFrom();
        jdbc.sql("select pg_advisory_xact_lock(hashtextextended(:key, 0))")
                .param("key", "crm:policy:" + TenantContext.require() + ":" + draft.policyCode())
                .query((row, index) -> true).single();
        int published = sql("""
                update policies set status = 'PUBLISHED', effective_from = :effective,
                    published_at = now(), updated_at = now(), updated_by = :user, version_lock = version_lock + 1
                where tenant_id = :tenant and id = :id and status = 'DRAFT' and deleted_at is null
                """).param("effective", effective).param("user", user).param("id", id).update();
        if (published != 1) {
            throw new BusinessRuleException("POLICY_NOT_DRAFT", "Only draft versions can be published");
        }
        audit.record("Policy", id, AuditLog.Action.STATUS_CHANGE, "Published policy version");
        return adminView(id);
    }

    @Transactional
    public PolicyView acknowledge(Long id, AcknowledgeRequest request) {
        PolicyView current = caller("select " + COLUMNS + ", null::timestamptz as acknowledged_at from policies p "
                + " where p.id = :id and " + CURRENT + AUDIENCE).param("id", id)
                .query(PolicyView.class).optional().orElseThrow(() -> new NotFoundException("Current policy", id));
        long user = SecurityUtils.requireUserId();
        Long employee = sql("""
                select id from employees where tenant_id = :tenant and user_id = :user and deleted_at is null
                and status in ('ACTIVE', 'ON_NOTICE') order by id limit 1
                """).param("user", user).query(Long.class).optional()
                .orElseThrow(() -> new BusinessRuleException("EMPLOYEE_LINK_REQUIRED", "A linked employee profile is required"));
        OffsetDateTime acknowledgedAt = sql("""
                insert into policy_acknowledgements (tenant_id, policy_id, policy_version, employee_id, user_id,
                    signature_text, created_by)
                values (:tenant, :policy, :version, :employee, :user, :signature, :user)
                on conflict (policy_id, policy_version, employee_id) do nothing
                returning acknowledged_at
                """).param("policy", id).param("version", current.version()).param("employee", employee)
                .param("user", user).param("signature", request.signatureText()).query(OffsetDateTime.class).optional()
                .orElseGet(() -> sql("""
                        select acknowledged_at from policy_acknowledgements
                        where tenant_id = :tenant and policy_id = :policy and policy_version = :version and employee_id = :employee
                        """).param("policy", id).param("version", current.version()).param("employee", employee)
                        .query(OffsetDateTime.class).single());
        return new PolicyView(current.id(), current.title(), current.policyCode(), current.version(), current.category(),
                current.summary(), current.body(), current.fileId(), current.mandatory(), current.showPopupOnLogin(),
                current.appliesToRoleId(), current.appliesToBranchId(), current.effectiveFrom(), current.publishedAt(),
                current.supersededById(), current.status(), acknowledgedAt);
    }

    public List<Acknowledgement> acknowledgementReport(Long policyId, boolean pendingOnly, int page, int size) {
        requireEditor();
        PolicyView policy = adminView(policyId);
        return sql("""
                select e.id as employee_id, e.employee_code, u.name as employee_name,
                       ack.acknowledged_at, ack.signature_text
                from employees e join users u on u.id = e.user_id and u.tenant_id = e.tenant_id
                left join policy_acknowledgements ack on ack.tenant_id = e.tenant_id and ack.employee_id = e.id
                    and ack.policy_id = :policy and ack.policy_version = :version and ack.deleted_at is null
                where e.tenant_id = :tenant and e.deleted_at is null and e.status in ('ACTIVE', 'ON_NOTICE')
                  and u.deleted_at is null and (:role is null or u.role_id = :role)
                  and (:branch is null or e.branch_id = :branch)
                  and (not :pendingOnly or ack.id is null)
                order by e.employee_code, e.id limit :size offset :offset
                """).param("policy", policyId).param("version", policy.version())
                .param("role", policy.appliesToRoleId(), Types.BIGINT).param("branch", policy.appliesToBranchId(), Types.BIGINT)
                .param("pendingOnly", pendingOnly)
                .param("size", size).param("offset", (long) page * size).query(Acknowledgement.class).list();
    }

    @Transactional
    public int supersedeVersions(LocalDate date) {
        return sql("""
                update policies p set status = 'SUPERSEDED', superseded_by_id = latest.id,
                    updated_at = now(), version_lock = p.version_lock + 1
                from (select distinct on (policy_code) policy_code, id
                    from policies where tenant_id = :tenant and status = 'PUBLISHED' and deleted_at is null
                        and effective_from <= :day
                    order by policy_code, effective_from desc, published_at desc, id desc) latest
                where p.tenant_id = :tenant and p.policy_code = latest.policy_code and p.id <> latest.id
                  and p.status = 'PUBLISHED' and p.deleted_at is null and p.effective_from <= :day
                """).param("day", date).update();
    }

    private void validateAudience(Long role, Long branch) {
        boolean valid = sql("""
                select (:role is null or exists(select 1 from roles where tenant_id = :tenant and id = :role and deleted_at is null))
                   and (:branch is null or exists(select 1 from branches where tenant_id = :tenant and id = :branch and deleted_at is null))
                """).param("role", role, Types.BIGINT).param("branch", branch, Types.BIGINT).query(Boolean.class).single();
        if (!valid) {
            throw new BusinessRuleException("POLICY_AUDIENCE", "Choose a valid role and branch for this tenant");
        }
    }

    private PolicyView adminView(Long id) {
        return sql("select " + COLUMNS + ", null::timestamptz as acknowledged_at from policies p "
                + "where p.tenant_id = :tenant and p.id = :id and p.deleted_at is null")
                .param("id", id).query(PolicyView.class).optional().orElseThrow(() -> new NotFoundException("Policy", id));
    }

    private JdbcClient.StatementSpec caller(String statement) {
        var user = SecurityUtils.requireUser();
        return sql(statement).param("user", user.getId()).param("role", user.getRoleId(), Types.BIGINT)
                .param("branch", user.getBranchId(), Types.BIGINT).param("today", today());
    }

    private void requireEditor() {
        if (SecurityUtils.requireUser().getDataScope() != DataScope.ALL) {
            throw new AccessDeniedDataScopeException();
        }
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    private LocalDate today() {
        return LocalDate.now(ZoneId.of(tenants.getById(TenantContext.require()).getTimezone()));
    }

    public enum Category { HR, IT, SECURITY, PRIVACY, CALL_SCRIPT, PHARMACY_COMPLIANCE, CODE_OF_CONDUCT, LEAVE, OTHER }
    public record PolicyRequest(@NotBlank @Size(max = 200) String title,
            @NotBlank @Pattern(regexp = "[a-zA-Z0-9_-]{1,40}") String policyCode,
            @NotBlank @Size(max = 20) String version, Category category, @Size(max = 600) String summary,
            @Size(max = 100000) String body, @Positive Long fileId, boolean mandatory, boolean showPopupOnLogin,
            @Positive Long appliesToRoleId, @Positive Long appliesToBranchId, LocalDate effectiveFrom) {}

    public record PolicyView(Long id, String title, String policyCode, String version, String category, String summary,
            String body, Long fileId, boolean mandatory, boolean showPopupOnLogin, Long appliesToRoleId,
            Long appliesToBranchId, LocalDate effectiveFrom, OffsetDateTime publishedAt,
            Long supersededById, String status, OffsetDateTime acknowledgedAt) {}

    public record AcknowledgeRequest(@Size(max = 200) String signatureText) {}
    public record Acknowledgement(Long employeeId, String employeeCode, String employeeName,
                                  OffsetDateTime acknowledgedAt, String signatureText) {}
}
