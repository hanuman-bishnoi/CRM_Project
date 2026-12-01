package com.agency.crm.telecaller.entity;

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
@Table(name = "campaign_leads")
@Getter
@Setter
public class CampaignLead extends TenantEntity {

    public enum Status { PENDING, CALLED, CONNECTED, SKIPPED, FAILED }

    @Column(name = "campaign_id", nullable = false)
    private Long campaignId;

    @Column(name = "lead_id", nullable = false)
    private Long leadId;

    @Column(name = "assigned_to")
    private Long assignedTo;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PENDING;

    @Column(name = "attempts", nullable = false)
    private int attempts = 0;

    @Column(name = "last_call_id")
    private Long lastCallId;

    @Column(name = "last_attempt_at")
    private Instant lastAttemptAt;
}
