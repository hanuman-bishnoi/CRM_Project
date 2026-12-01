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

/**
 * A call the agent made from their own phone and then logged here
 * (blueprint V1: no in-app dialer, no live monitoring).
 */
@Entity
@Table(name = "call_logs")
@Getter
@Setter
public class CallLog extends TenantEntity {

    public enum Direction { INBOUND, OUTBOUND }

    public enum Status {
        CONNECTED, NOT_REACHABLE, BUSY, NO_ANSWER, SWITCHED_OFF, WRONG_NUMBER
    }

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "patient_id")
    private Long patientId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(name = "direction", nullable = false, length = 10)
    private Direction direction = Direction.OUTBOUND;

    @Column(name = "from_number", length = 20)
    private String fromNumber;

    @Column(name = "to_number", length = 20)
    private String toNumber;

    @Column(name = "started_at", nullable = false)
    private Instant startedAt;

    @Column(name = "ended_at")
    private Instant endedAt;

    @Column(name = "duration_sec", nullable = false)
    private int durationSec = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.CONNECTED;

    @Column(name = "disposition_id")
    private Long dispositionId;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    /** Reserved for a V2 telephony provider's call id. */
    @Column(name = "provider_call_id", length = 100)
    private String providerCallId;

    @Column(name = "recording_id")
    private Long recordingId;

    @Column(name = "campaign_id")
    private Long campaignId;

    @Column(name = "script_id")
    private Long scriptId;

    public boolean isConnected() {
        return status == Status.CONNECTED;
    }
}
