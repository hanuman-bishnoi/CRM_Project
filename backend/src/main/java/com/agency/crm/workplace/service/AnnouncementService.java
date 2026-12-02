package com.agency.crm.workplace.service;

import com.agency.crm.common.exception.AccessDeniedDataScopeException;
import com.agency.crm.common.exception.BusinessRuleException;
import com.agency.crm.common.exception.NotFoundException;
import com.agency.crm.common.notification.NotificationService;
import com.agency.crm.common.security.DataScope;
import com.agency.crm.common.security.SecurityUtils;
import com.agency.crm.common.tenant.TenantContext;
import com.agency.crm.communication.entity.Notification;
import com.agency.crm.system.entity.AuditLog;
import com.agency.crm.system.service.AuditService;
import com.agency.crm.system.service.FileService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnnouncementService {
    private static final String TARGET_MATCH = """
            exists (
                select 1 from announcement_targets t
                where t.tenant_id = :tenant and t.announcement_id = a.id and t.deleted_at is null and
                    (t.target_type = 'ALL'
                    or (t.target_type = 'BRANCH' and t.branch_id = u.branch_id)
                    or (t.target_type = 'TEAM' and t.team_id = u.team_id)
                    or (t.target_type = 'ROLE' and t.role_id = u.role_id)
                    or (t.target_type = 'USER' and t.user_id = u.id)
                    or (t.target_type = 'DEPARTMENT' and exists (select 1 from employees e
                        where e.tenant_id = :tenant and e.user_id = u.id and e.department_id = t.department_id
                        and e.deleted_at is null and e.status in ('ACTIVE', 'ON_NOTICE'))))
            )
            """;
    private static final String COLUMNS = """
            a.id, a.title, a.body, a.category, a.severity, a.file_id, a.is_pinned as pinned,
            a.requires_acknowledgement, a.show_popup_on_login, a.published_at, a.expires_at,
            a.status, a.total_targets, a.read_count
            """;

    private final JdbcClient jdbc;
    private final FileService files;
    private final NotificationService notifications;
    private final AuditService audit;

    public List<Announcement> feed(int page, int size) {
        return sql("""
                select %s, r.read_at, r.acknowledged_at
                from announcements a
                join users u on u.id = :user and u.tenant_id = a.tenant_id and u.deleted_at is null
                left join announcement_reads r on r.tenant_id = a.tenant_id and r.announcement_id = a.id
                    and r.user_id = u.id and r.deleted_at is null
                where a.tenant_id = :tenant and a.deleted_at is null and a.status = 'PUBLISHED'
                  and (a.expires_at is null or a.expires_at > now()) and %s
                order by a.is_pinned desc, a.published_at desc, a.id desc limit :size offset :offset
                """.formatted(COLUMNS, TARGET_MATCH)).param("user", SecurityUtils.requireUserId())
                .param("size", size).param("offset", (long) page * size).query(Announcement.class).list();
    }

    public List<Reader> readers(Long id, int page, int size) {
        requireEditor(id);
        return sql("""
                select u.id as user_id, u.name, r.read_at, r.acknowledged_at
                from announcement_reads r
                join users u on u.tenant_id = r.tenant_id and u.id = r.user_id
                where r.tenant_id = :tenant and r.announcement_id = :id and r.deleted_at is null
                order by r.read_at desc, r.id desc limit :size offset :offset
                """).param("id", id).param("size", size).param("offset", (long) page * size)
                .query(Reader.class).list();
    }

    @Transactional
    public Announcement create(AnnouncementRequest request) {
        var caller = SecurityUtils.requireUser();
        List<Target> targets = request.targets() == null || request.targets().isEmpty()
                ? List.of(new Target(TargetType.ALL, null)) : request.targets().stream().distinct().toList();
        targets.forEach(this::validateTarget);
        if (request.fileId() != null) {
            var file = files.getMetadata(request.fileId());
            if (caller.getDataScope() != DataScope.ALL && !caller.getId().equals(file.getUploadedBy())) {
                throw new AccessDeniedDataScopeException();
            }
        }
        if (request.expiresAt() != null && !request.expiresAt().isAfter(OffsetDateTime.now())) {
            throw new BusinessRuleException("ANNOUNCEMENT_EXPIRY", "Choose a future expiry time");
        }
        long id = sql("""
                insert into announcements (tenant_id, title, body, category, severity, file_id, is_pinned,
                    requires_acknowledgement, show_popup_on_login, expires_at, created_by)
                values (:tenant, :title, :body, :category, :severity, :file, :pinned, :ack, :popup, :expires, :user)
                returning id
                """).param("title", request.title().strip()).param("body", request.body())
                .param("category", request.category() == null ? "GENERAL" : request.category().name())
                .param("severity", request.severity() == null ? "INFO" : request.severity().name())
                .param("file", request.fileId(), Types.BIGINT).param("pinned", request.pinned())
                .param("ack", request.requiresAcknowledgement()).param("popup", request.showPopupOnLogin())
                .param("expires", request.expiresAt(), Types.TIMESTAMP_WITH_TIMEZONE)
                .param("user", caller.getId()).query(Long.class).single();
        for (Target target : targets) {
            sql("""
                    insert into announcement_targets (tenant_id, announcement_id, target_type,
                        branch_id, department_id, team_id, role_id, user_id, created_by)
                    values (:tenant, :id, :type, :branch, :department, :team, :role, :user, :creator)
                    """).param("id", id).param("type", target.type().name())
                    .param("branch", target.idFor(TargetType.BRANCH), Types.BIGINT)
                    .param("department", target.idFor(TargetType.DEPARTMENT), Types.BIGINT)
                    .param("team", target.idFor(TargetType.TEAM), Types.BIGINT)
                    .param("role", target.idFor(TargetType.ROLE), Types.BIGINT)
                    .param("user", target.idFor(TargetType.USER), Types.BIGINT).param("creator", caller.getId()).update();
        }
        audit.record("Announcement", id, AuditLog.Action.CREATE, "Created announcement draft");
        return administrativeView(id);
    }

    @Transactional
    boolean publishCelebration(Long employeeId, Notification.Type type, LocalDate date,
                               OffsetDateTime expiry, String message) {
        return sql("""
                with published as (
                    insert into announcements (tenant_id, title, body, category, status, published_at, expires_at,
                        is_auto_generated, auto_source, auto_employee_id, auto_event_date, total_targets)
                    select :tenant, :title, :body, 'CELEBRATION', 'PUBLISHED', now(), :expiry,
                        true, :source, :employee, :date, count(*)
                    from users where tenant_id = :tenant and status = 'ACTIVE' and deleted_at is null
                    on conflict on constraint uq_celebration_announcement do nothing
                    returning id
                )
                insert into announcement_targets (tenant_id, announcement_id, target_type)
                select :tenant, id, 'ALL' from published
                """).param("title", type == Notification.Type.BIRTHDAY ? "Birthday" : "Work anniversary")
                .param("body", message).param("expiry", expiry)
                .param("source", type.name()).param("employee", employeeId).param("date", date).update() == 1;
    }

    @Transactional
    public Announcement publish(Long id) {
        requireEditor(id);
        int changed = sql("""
                update announcements set status = 'PUBLISHED', published_at = now(),
                    updated_at = now(), updated_by = :user, version = version + 1
                where tenant_id = :tenant and id = :id and status = 'DRAFT' and deleted_at is null
                  and (expires_at is null or expires_at > now())
                """).param("id", id).param("user", SecurityUtils.requireUserId()).update();
        if (changed != 1) {
            throw new BusinessRuleException("ANNOUNCEMENT_NOT_PUBLISHABLE", "Publish an unexpired draft announcement");
        }
        List<Long> recipients = sql("""
                select u.id from users u join announcements a on a.tenant_id = u.tenant_id and a.id = :id
                where u.tenant_id = :tenant and u.deleted_at is null and u.status = 'ACTIVE' and
                """ + TARGET_MATCH).param("id", id).query(Long.class).list();
        sql("update announcements set total_targets = :count where tenant_id = :tenant and id = :id")
                .param("id", id).param("count", recipients.size()).update();
        Announcement announcement = administrativeView(id);
        notifications.notifyAll(recipients, Notification.Type.ANNOUNCEMENT, announcement.title(),
                "A new announcement is available.", "ANNOUNCEMENT", id, "/announcements");
        audit.record("Announcement", id, AuditLog.Action.STATUS_CHANGE, "Published announcement");
        return announcement;
    }

    @Transactional
    public void archive(Long id) {
        requireEditor(id);
        sql("""
                update announcements set status = 'ARCHIVED', updated_at = now(), updated_by = :user,
                    version = version + 1 where tenant_id = :tenant and id = :id and status <> 'ARCHIVED'
                """).param("id", id).param("user", SecurityUtils.requireUserId()).update();
    }

    @Transactional
    public ReadReceipt read(Long id, boolean acknowledge) {
        long user = SecurityUtils.requireUserId();
        var permitted = sql("""
                select a.requires_acknowledgement from announcements a
                join users u on u.id = :user and u.tenant_id = a.tenant_id and u.deleted_at is null
                where a.tenant_id = :tenant and a.id = :id and a.deleted_at is null and a.status = 'PUBLISHED'
                  and (a.expires_at is null or a.expires_at > now()) and
                """ + TARGET_MATCH).param("id", id).param("user", user).query(Boolean.class).optional()
                .orElseThrow(() -> new NotFoundException("Announcement", id));
        if (acknowledge && !permitted) {
            throw new BusinessRuleException("ANNOUNCEMENT_ACK_NOT_REQUIRED", "This announcement does not request acknowledgement");
        }
        sql("""
                with first_read as (
                    insert into announcement_reads (tenant_id, announcement_id, user_id, acknowledged_at, created_by)
                    values (:tenant, :id, :user, case when :ack then now() end, :user)
                    on conflict (announcement_id, user_id) do nothing returning id
                )
                update announcements set read_count = read_count + 1, updated_at = now()
                where tenant_id = :tenant and id = :id and exists (select 1 from first_read)
                """).param("id", id).param("user", user).param("ack", acknowledge).update();
        if (acknowledge) {
            sql("""
                    update announcement_reads set acknowledged_at = now(), updated_at = now(), version = version + 1
                    where tenant_id = :tenant and announcement_id = :id and user_id = :user and acknowledged_at is null
                    """).param("id", id).param("user", user).update();
        }
        return sql("""
                select read_at, acknowledged_at from announcement_reads
                where tenant_id = :tenant and announcement_id = :id and user_id = :user
                """).param("id", id).param("user", user).query(ReadReceipt.class).single();
    }

    @Transactional
    public int expire() {
        return sql("""
                update announcements set status = 'EXPIRED', updated_at = now(), version = version + 1
                where tenant_id = :tenant and status = 'PUBLISHED' and expires_at <= now() and deleted_at is null
                """).update();
    }

    private void validateTarget(Target target) {
        var caller = SecurityUtils.requireUser();
        if (caller.getDataScope() != DataScope.ALL && (caller.getDataScope() != DataScope.BRANCH
                || target.type() != TargetType.BRANCH || caller.getBranchId() == null
                || !caller.getBranchId().equals(target.id()))) {
            throw new AccessDeniedDataScopeException();
        }
        if (target.type() == TargetType.ALL && target.id() == null) {
            return;
        }
        if (target.type() == TargetType.ALL || target.id() == null) {
            throw new BusinessRuleException("ANNOUNCEMENT_TARGET", "Provide an ID for the selected audience type");
        }
        String table = switch (target.type()) {
            case BRANCH -> "branches";
            case DEPARTMENT -> "departments";
            case TEAM -> "teams";
            case ROLE -> "roles";
            case USER -> "users";
            case ALL -> throw new IllegalStateException("Global audience has no table");
        };
        if (!sql("select exists(select 1 from " + table
                + " where tenant_id = :tenant and id = :id and deleted_at is null)")
                .param("id", target.id()).query(Boolean.class).single()) {
            throw new NotFoundException("Announcement target", target.id());
        }
    }

    private void requireEditor(Long id) {
        var caller = SecurityUtils.requireUser();
        boolean allowed = sql("""
                select exists (select 1 from announcements
                    where tenant_id = :tenant and id = :id and deleted_at is null and (:full or created_by = :user))
                """).param("id", id).param("user", caller.getId())
                .param("full", caller.getDataScope() == DataScope.ALL).query(Boolean.class).single();
        if (!allowed) {
            throw new NotFoundException("Editable announcement", id);
        }
    }

    private Announcement administrativeView(Long id) {
        return sql("select " + COLUMNS + ", null::timestamptz as read_at, null::timestamptz as acknowledged_at"
                + " from announcements a where a.tenant_id = :tenant and a.id = :id")
                .param("id", id).query(Announcement.class).single();
    }

    private JdbcClient.StatementSpec sql(String statement) {
        return jdbc.sql(statement).param("tenant", TenantContext.require());
    }

    public enum TargetType { ALL, BRANCH, DEPARTMENT, TEAM, ROLE, USER }
    public enum Category { GENERAL, HR, POLICY, CELEBRATION, ACHIEVEMENT, URGENT, HOLIDAY, TRAINING, COMPLIANCE }

    public record Target(@NotNull TargetType type, @Positive Long id) {
        Long idFor(TargetType candidate) { return candidate == type ? id : null; }
    }

    public record AnnouncementRequest(@NotBlank @Size(max = 200) String title,
            @NotBlank @Size(max = 50000) String body, Category category, Notification.Severity severity,
            @Positive Long fileId, boolean pinned, boolean requiresAcknowledgement, boolean showPopupOnLogin,
            OffsetDateTime expiresAt, @Size(max = 100) List<@NotNull @Valid Target> targets) {}

    public record Announcement(Long id, String title, String body, String category, String severity,
            Long fileId, boolean pinned, boolean requiresAcknowledgement, boolean showPopupOnLogin,
            OffsetDateTime publishedAt, OffsetDateTime expiresAt, String status, int totalTargets, int readCount,
            OffsetDateTime readAt, OffsetDateTime acknowledgedAt) {}

    public record ReadReceipt(OffsetDateTime readAt, OffsetDateTime acknowledgedAt) {}
    public record Reader(Long userId, String name, OffsetDateTime readAt, OffsetDateTime acknowledgedAt) {}
}
