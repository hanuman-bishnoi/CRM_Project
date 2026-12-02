package com.agency.crm.sales.entity;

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

import java.time.Instant;

@Entity
@Table(name = "meetings")
@Getter
@Setter
public class Meeting extends TenantEntity {

    public enum MeetingType { IN_PERSON, PHONE, VIDEO }

    public enum Status { SCHEDULED, COMPLETED, CANCELLED, NO_SHOW }

    @Column(name = "title", nullable = false, length = 180)
    private String title;

    @Enumerated(EnumType.STRING)
    @Column(name = "meeting_type", nullable = false, length = 20)
    private MeetingType meetingType = MeetingType.IN_PERSON;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "deal_id")
    private Long dealId;

    @Column(name = "organizer_id", nullable = false)
    private Long organizerId;

    /** JSON array of invited user ids. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "participants", columnDefinition = "jsonb")
    private String participants;

    @Column(name = "location", length = 250)
    private String location;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(name = "ends_at", nullable = false)
    private Instant endsAt;

    @Column(name = "agenda", columnDefinition = "text")
    private String agenda;

    @Column(name = "minutes", columnDefinition = "text")
    private String minutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.SCHEDULED;
}
