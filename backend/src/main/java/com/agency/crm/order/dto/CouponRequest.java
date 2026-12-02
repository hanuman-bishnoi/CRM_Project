package com.agency.crm.order.dto;

import com.agency.crm.order.entity.Coupon;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.time.LocalDate;

public record CouponRequest(@NotBlank @Pattern(regexp = "[a-zA-Z0-9_-]{1,40}") String code,
        @Size(max = 300) String description, @NotNull Coupon.DiscountType discountType,
        @NotNull @Positive @Digits(integer = 10, fraction = 2) BigDecimal discountValue,
        @Positive @Digits(integer = 10, fraction = 2) BigDecimal maxDiscount,
        @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal minOrderValue,
        @NotNull LocalDate validFrom, @NotNull LocalDate validTill,
        @Positive Integer usageLimit, @Positive Integer usageLimitPerPatient,
        Coupon.AppliesTo appliesTo, @Positive Long appliesRefId, Boolean active) {}
