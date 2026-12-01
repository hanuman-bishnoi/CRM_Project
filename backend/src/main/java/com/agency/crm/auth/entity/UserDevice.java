package com.agency.crm.auth.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "user_devices")
@Getter
@Setter
public class UserDevice extends TenantEntity {

    @Column(name = "user_id", nullable = false)
    private Long userId;

    /** SHA-256 of user agent + client device id, so the raw fingerprint is not stored. */
    @Column(name = "device_hash", nullable = false, length = 128)
    private String deviceHash;

    @Column(name = "device_name", length = 120)
    private String deviceName;

    @Column(name = "platform", length = 40)
    private String platform;

    @Column(name = "app_version", length = 30)
    private String appVersion;

    @Column(name = "trusted", nullable = false)
    private boolean trusted = false;

    @Column(name = "last_ip", length = 45)
    private String lastIp;

    @Column(name = "last_seen_at")
    private Instant lastSeenAt;
}
