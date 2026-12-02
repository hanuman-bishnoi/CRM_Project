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
import java.math.RoundingMode;
import java.time.LocalDate;

@Entity
@Table(name = "sales_targets")
@Getter
@Setter
public class SalesTarget extends TenantEntity {

    public enum TargetType { USER, TEAM, BRANCH }

    public enum Metric { REVENUE, DEALS_WON, ORDERS, CALLS, LEADS_CONVERTED }

    public enum PeriodType { DAILY, WEEKLY, MONTHLY, QUARTERLY, YEARLY }

    @Enumerated(EnumType.STRING)
    @Column(name = "target_type", nullable = false, length = 20)
    private TargetType targetType = TargetType.USER;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "team_id")
    private Long teamId;

    @Column(name = "branch_id")
    private Long branchId;

    @Enumerated(EnumType.STRING)
    @Column(name = "metric", nullable = false, length = 30)
    private Metric metric = Metric.REVENUE;

    @Enumerated(EnumType.STRING)
    @Column(name = "period_type", nullable = false, length = 20)
    private PeriodType periodType = PeriodType.MONTHLY;

    @Column(name = "period_start", nullable = false)
    private LocalDate periodStart;

    @Column(name = "period_end", nullable = false)
    private LocalDate periodEnd;

    @Column(name = "target_value", nullable = false, precision = 16, scale = 2)
    private BigDecimal targetValue;

    @Column(name = "achieved_value", nullable = false, precision = 16, scale = 2)
    private BigDecimal achievedValue = BigDecimal.ZERO;

    public BigDecimal achievementPercent() {
        if (targetValue == null || targetValue.signum() == 0) {
            return BigDecimal.ZERO;
        }
        return achievedValue.multiply(BigDecimal.valueOf(100))
                .divide(targetValue, 1, RoundingMode.HALF_UP);
    }
}
