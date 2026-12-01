package com.agency.crm.system.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
public class AuditLog extends TenantEntity {

    public enum Action {
        CREATE, UPDATE, DELETE, RESTORE, LOGIN, LOGIN_FAILED, LOGOUT,
        PASSWORD_CHANGE, PASSWORD_RESET, ROLE_CHANGE, PERMISSION_CHANGE,
        EXPORT, IMPORT, DOWNLOAD, RECORDING_PLAY, VIEW_SENSITIVE, APPROVE,
        REJECT, CANCEL, STATUS_CHANGE, FORCE_LOGOUT, CONSENT_WITHDRAWN, SETTINGS_CHANGE
    }

    @Column(name = "entity", nullable = false, length = 60)
    private String entity;

    @Column(name = "entity_id")
    private Long entityId;

    @Enumerated(EnumType.STRING)
    @Column(name = "action", nullable = false, length = 40)
    private Action action;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "user_name", length = 120)
    private String userName;

    @Column(name = "role_code", length = 50)
    private String roleCode;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 400)
    private String userAgent;

    @Column(name = "request_id", length = 64)
    private String requestId;

    @Column(name = "http_method", length = 10)
    private String httpMethod;

    @Column(name = "endpoint", length = 250)
    private String endpoint;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "old_value", columnDefinition = "jsonb")
    private String oldValue;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "new_value", columnDefinition = "jsonb")
    private String newValue;

    @Column(name = "changed_fields", length = 600)
    private String changedFields;

    @Column(name = "description", length = 400)
    private String description;

    /** Health data, recordings and PII reads are flagged for compliance reporting. */
    @Column(name = "is_sensitive", nullable = false)
    private boolean sensitive = false;
}
