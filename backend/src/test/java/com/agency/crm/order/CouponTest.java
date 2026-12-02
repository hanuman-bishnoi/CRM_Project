package com.agency.crm.order;

import com.agency.crm.order.entity.Coupon;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CouponTest {
    @Test
    void capsPercentageDiscountOnEligibleItems() {
        Coupon coupon = new Coupon();
        coupon.setDiscountValue(new BigDecimal("25"));
        coupon.setMaxDiscount(new BigDecimal("50"));
        coupon.setMinOrderValue(new BigDecimal("300"));

        assertThat(coupon.discountFor(new BigDecimal("299.99"))).isZero();
        assertThat(coupon.discountForEligibleSubtotal(new BigDecimal("120"))).isEqualByComparingTo("30.00");
        assertThat(coupon.discountForEligibleSubtotal(new BigDecimal("500"))).isEqualByComparingTo("50.00");
    }

    @Test
    void flatDiscountCannotExceedEligibleSubtotal() {
        Coupon coupon = new Coupon();
        coupon.setDiscountType(Coupon.DiscountType.FLAT);
        coupon.setDiscountValue(new BigDecimal("500"));

        assertThat(coupon.discountForEligibleSubtotal(new BigDecimal("142.50"))).isEqualByComparingTo("142.50");
    }
}
