package com.agency.crm.sales.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A field visit. Location is captured once at check-in and once at check-out;
 * there is no live tracking in V1 (blueprint 1.1).
 */
@Entity
@Table(name = "field_visits")
@Getter
@Setter
public class FieldVisit extends TenantEntity {

    public enum Outcome { INTERESTED, NOT_INTERESTED, ORDER_PLACED, FOLLOW_UP, NOT_AVAILABLE }

    public enum Status { PLANNED, CHECKED_IN, COMPLETED, CANCELLED }

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(name = "customer_id")
    private Long customerId;

    @Column(name = "lead_id")
    private Long leadId;

    @Column(name = "purpose", length = 200)
    private String purpose;

    @Column(name = "planned_at")
    private Instant plannedAt;

    @Column(name = "check_in_at")
    private Instant checkInAt;

    @Column(name = "check_in_lat", precision = 10, scale = 7)
    private BigDecimal checkInLat;

    @Column(name = "check_in_lng", precision = 10, scale = 7)
    private BigDecimal checkInLng;

    @Column(name = "check_in_address", length = 300)
    private String checkInAddress;

    @Column(name = "check_in_selfie_file_id")
    private Long checkInSelfieFileId;

    @Column(name = "check_out_at")
    private Instant checkOutAt;

    @Column(name = "check_out_lat", precision = 10, scale = 7)
    private BigDecimal checkOutLat;

    @Column(name = "check_out_lng", precision = 10, scale = 7)
    private BigDecimal checkOutLng;

    @Column(name = "duration_minutes")
    private Integer durationMinutes;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", length = 30)
    private Outcome outcome;

    @Column(name = "notes", columnDefinition = "text")
    private String notes;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PLANNED;
}
