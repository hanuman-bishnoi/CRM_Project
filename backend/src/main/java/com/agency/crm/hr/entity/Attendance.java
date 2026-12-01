package com.agency.crm.hr.entity;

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
import java.time.LocalDate;

/**
 * One row per employee per day (unique). Location and IP are captured at the
 * moment of clock-in or clock-out only, never tracked continuously.
 */
@Entity
@Table(name = "attendance")
@Getter
@Setter
public class Attendance extends TenantEntity {

    public enum Status { PRESENT, ABSENT, HALF_DAY, LEAVE, LATE, WEEK_OFF, HOLIDAY }

    public enum Source { WEB, MOBILE, MANUAL, IMPORT }

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "attendance_date", nullable = false)
    private LocalDate attendanceDate;

    @Column(name = "shift_id")
    private Long shiftId;

    @Column(name = "clock_in_at")
    private Instant clockInAt;

    @Column(name = "clock_out_at")
    private Instant clockOutAt;

    @Column(name = "clock_in_lat", precision = 10, scale = 7)
    private BigDecimal clockInLat;

    @Column(name = "clock_in_lng", precision = 10, scale = 7)
    private BigDecimal clockInLng;

    @Column(name = "clock_out_lat", precision = 10, scale = 7)
    private BigDecimal clockOutLat;

    @Column(name = "clock_out_lng", precision = 10, scale = 7)
    private BigDecimal clockOutLng;

    @Column(name = "clock_in_ip", length = 45)
    private String clockInIp;

    @Column(name = "clock_out_ip", length = 45)
    private String clockOutIp;

    @Column(name = "selfie_file_id")
    private Long selfieFileId;

    @Column(name = "work_minutes", nullable = false)
    private int workMinutes = 0;

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes = 0;

    @Column(name = "overtime_minutes", nullable = false)
    private int overtimeMinutes = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private Status status = Status.PRESENT;

    @Column(name = "is_late", nullable = false)
    private boolean late = false;

    @Column(name = "late_minutes", nullable = false)
    private int lateMinutes = 0;

    @Column(name = "early_out_minutes", nullable = false)
    private int earlyOutMinutes = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 20)
    private Source source = Source.WEB;

    @Column(name = "remarks", length = 300)
    private String remarks;

    @Column(name = "approved_by")
    private Long approvedBy;

    @Column(name = "approved_at")
    private Instant approvedAt;

    public boolean isClockedIn() {
        return clockInAt != null && clockOutAt == null;
    }
}
