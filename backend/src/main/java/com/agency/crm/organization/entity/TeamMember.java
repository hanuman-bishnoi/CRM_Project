package com.agency.crm.organization.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "team_members")
@Getter
@Setter
public class TeamMember extends TenantEntity {

    @Column(name = "team_id", nullable = false)
    private Long teamId;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "is_leader", nullable = false)
    private boolean leader = false;

    @Column(name = "joined_on", nullable = false)
    private LocalDate joinedOn = LocalDate.now();

    @Column(name = "left_on")
    private LocalDate leftOn;

    public boolean isActive() {
        return leftOn == null;
    }
}
