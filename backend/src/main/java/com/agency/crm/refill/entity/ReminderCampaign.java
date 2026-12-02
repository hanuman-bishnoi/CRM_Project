package com.agency.crm.refill.entity;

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

import java.time.LocalDate;

/** A themed push such as a festival offer or a win-back drive. */
@Entity
@Table(name = "reminder_campaigns")
@Getter
@Setter
public class ReminderCampaign extends TenantEntity {

    public enum CampaignType { REFILL, ADHERENCE, FESTIVAL, HEALTH_CHECK, PAYMENT_DUE, WIN_BACK }

    public enum Status { DRAFT, ACTIVE, PAUSED, COMPLETED, CANCELLED }

    @Column(name = "name", nullable = false, length = 150)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "campaign_type", nullable = false, length = 25)
    private CampaignType campaignType = CampaignType.REFILL;

    @Column(name = "template_id")
    private Long templateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "target_filter", columnDefinition = "jsonb")
    private String targetFilter;

    @Column(name = "team_id")
    private Long teamId;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Column(name = "total_targets", nullable = false)
    private int totalTargets = 0;

    @Column(name = "contacted_count", nullable = false)
    private int contactedCount = 0;

    @Column(name = "converted_count", nullable = false)
    private int convertedCount = 0;
}
