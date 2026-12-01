package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "login_attempts")
@Getter
@Setter
public class LoginAttempt extends TenantEntity {

    /** Email or phone exactly as typed. */
    @Column(name = "identifier", nullable = false, length = 150)
    private String identifier;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "successful", nullable = false)
    private boolean successful;

    /** BAD_CREDENTIALS, ACCOUNT_LOCKED, INACTIVE, TWO_FACTOR_FAILED, RATE_LIMITED. */
    @Column(name = "failure_code", length = 40)
    private String failureCode;

    @Column(name = "ip_address", length = 45)
    private String ipAddress;

    @Column(name = "user_agent", length = 400)
    private String userAgent;

    @Column(name = "attempted_at", nullable = false)
    private Instant attemptedAt = Instant.now();

    public static LoginAttempt failure(String identifier, Long userId, String code, String ip, String agent) {
        LoginAttempt attempt = new LoginAttempt();
        attempt.setIdentifier(identifier);
        attempt.setUserId(userId);
        attempt.setSuccessful(false);
        attempt.setFailureCode(code);
        attempt.setIpAddress(ip);
        attempt.setUserAgent(agent);
        return attempt;
    }

    public static LoginAttempt success(String identifier, Long userId, String ip, String agent) {
        LoginAttempt attempt = new LoginAttempt();
        attempt.setIdentifier(identifier);
        attempt.setUserId(userId);
        attempt.setSuccessful(true);
        attempt.setIpAddress(ip);
        attempt.setUserAgent(agent);
        return attempt;
    }
}
