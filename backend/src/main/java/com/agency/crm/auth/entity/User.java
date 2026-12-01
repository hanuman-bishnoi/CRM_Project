package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "users")
@Getter
@Setter
public class User extends TenantEntity {

    public enum Status { ACTIVE, INACTIVE, LOCKED }

    @Column(name = "name", nullable = false, length = 100)
    private String name;

    @Column(name = "email", nullable = false, length = 150)
    private String email;

    @Column(name = "phone", nullable = false, length = 20)
    private String phone;

    @Column(name = "password_hash", nullable = false, length = 100)
    private String passwordHash;

    @Column(name = "role_id", nullable = false)
    private Long roleId;

    @Column(name = "branch_id")
    private Long branchId;

    @Column(name = "team_id")
    private Long teamId;

    @Column(name = "reporting_to")
    private Long reportingTo;

    @Column(name = "employee_code", length = 40)
    private String employeeCode;

    @Column(name = "avatar_file_id")
    private Long avatarFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.ACTIVE;

    @Column(name = "must_change_password", nullable = false)
    private boolean mustChangePassword = false;

    @Column(name = "two_factor_enabled", nullable = false)
    private boolean twoFactorEnabled = false;

    /** TOTP shared secret, AES encrypted at rest. */
    @Column(name = "two_factor_secret", length = 255)
    private String twoFactorSecret;

    @Column(name = "two_factor_backup_codes", columnDefinition = "text")
    private String twoFactorBackupCodes;

    @Column(name = "failed_attempts", nullable = false)
    private int failedAttempts = 0;

    @Column(name = "locked_until")
    private Instant lockedUntil;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    @Column(name = "password_changed_at")
    private Instant passwordChangedAt;

    public boolean isCurrentlyLocked() {
        return status == Status.LOCKED
                || (lockedUntil != null && lockedUntil.isAfter(Instant.now()));
    }

    public boolean canLogIn() {
        return status == Status.ACTIVE && !isDeleted() && !isCurrentlyLocked();
    }
}
