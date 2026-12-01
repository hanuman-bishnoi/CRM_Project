package com.agency.crm.hr.entity;

import com.agency.crm.common.domain.TenantEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalTime;

@Entity
@Table(name = "shifts")
@Getter
@Setter
public class Shift extends TenantEntity {

    @Column(name = "name", nullable = false, length = 80)
    private String name;

    @Column(name = "start_time", nullable = false)
    private LocalTime startTime;

    @Column(name = "end_time", nullable = false)
    private LocalTime endTime;

    /** Minutes after start_time before a clock-in counts as late. */
    @Column(name = "grace_minutes", nullable = false)
    private int graceMinutes = 10;

    @Column(name = "half_day_hours", nullable = false, precision = 4, scale = 2)
    private BigDecimal halfDayHours = BigDecimal.valueOf(4);

    @Column(name = "full_day_hours", nullable = false, precision = 4, scale = 2)
    private BigDecimal fullDayHours = BigDecimal.valueOf(8);

    @Column(name = "break_minutes", nullable = false)
    private int breakMinutes = 60;

    @Column(name = "is_night_shift", nullable = false)
    private boolean nightShift = false;

    /** Comma separated day names, e.g. SUNDAY or SATURDAY,SUNDAY. */
    @Column(name = "week_offs", nullable = false, length = 40)
    private String weekOffs = "SUNDAY";

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}
