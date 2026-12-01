package com.agency.crm.telecaller.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "call_dispositions")
@Getter
@Setter
public class CallDisposition extends TenantEntity {

    public enum OutcomeType { POSITIVE, NEUTRAL, NEGATIVE, INVALID }

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome_type", nullable = false, length = 20)
    private OutcomeType outcomeType = OutcomeType.NEUTRAL;

    @Column(name = "requires_follow_up", nullable = false)
    private boolean requiresFollowUp = false;

    /** Optional: logging this disposition moves the lead to this status. */
    @Column(name = "maps_to_status_id")
    private Long mapsToStatusId;

    @Column(name = "sort_order", nullable = false)
    private int sortOrder = 100;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
