package com.agency.crm.order.entity;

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
@Table(name = "coupons")
@Getter
@Setter
public class Coupon extends TenantEntity {

    public enum DiscountType { PERCENT, FLAT }

    public enum AppliesTo { ALL, CATEGORY, MEDICINE, FIRST_ORDER, REFILL }

    @Column(name = "code", nullable = false, length = 40)
    private String code;

    @Column(name = "description", length = 300)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", nullable = false, length = 20)
    private DiscountType discountType = DiscountType.PERCENT;

    @Column(name = "discount_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal discountValue;

    @Column(name = "max_discount", precision = 12, scale = 2)
    private BigDecimal maxDiscount;

    @Column(name = "min_order_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal minOrderValue = BigDecimal.ZERO;

    @Column(name = "valid_from", nullable = false)
    private LocalDate validFrom;

    @Column(name = "valid_till", nullable = false)
    private LocalDate validTill;

    @Column(name = "usage_limit")
    private Integer usageLimit;

    @Column(name = "usage_limit_per_patient", nullable = false)
    private int usageLimitPerPatient = 1;

    @Column(name = "used_count", nullable = false)
    private int usedCount = 0;

    @Enumerated(EnumType.STRING)
    @Column(name = "applies_to", nullable = false, length = 20)
    private AppliesTo appliesTo = AppliesTo.ALL;

    @Column(name = "applies_ref_id")
    private Long appliesRefId;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;

    public boolean isUsableOn(LocalDate date) {
        return active
                && !date.isBefore(validFrom)
                && !date.isAfter(validTill)
                && (usageLimit == null || usedCount < usageLimit);
    }

    /** Discount for an order value, capped by maxDiscount and the order value itself. */
    public BigDecimal discountFor(BigDecimal orderValue) {
        if (orderValue.compareTo(minOrderValue) < 0) {
            return BigDecimal.ZERO;
        }
        return discountForEligibleSubtotal(orderValue);
    }

    public BigDecimal discountForEligibleSubtotal(BigDecimal orderValue) {
        BigDecimal discount = discountType == DiscountType.PERCENT
                ? orderValue.multiply(discountValue)
                        .divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                : discountValue;

        if (maxDiscount != null && discount.compareTo(maxDiscount) > 0) {
            discount = maxDiscount;
        }
        return discount.min(orderValue).setScale(2, RoundingMode.HALF_UP);
    }
}
