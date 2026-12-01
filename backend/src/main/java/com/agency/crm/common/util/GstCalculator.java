package com.agency.crm.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * GST split for an invoice line.
 *
 * <p>Same state as the seller: CGST + SGST, each half the rate. Different state:
 * IGST at the full rate. The blueprint's must-pass test is that the CGST + SGST
 * total matches the expected amount and that nothing is double counted.
 */
public final class GstCalculator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final BigDecimal TWO = BigDecimal.valueOf(2);

    private GstCalculator() {
    }

    public record TaxSplit(
            BigDecimal taxableValue,
            BigDecimal cgst,
            BigDecimal sgst,
            BigDecimal igst,
            BigDecimal totalTax,
            BigDecimal lineTotal
    ) {
    }

    /**
     * @param taxableValue value after discount
     * @param gstRate      full GST rate, e.g. 12 for 12%
     * @param interState   true when the place of supply differs from the seller's state
     */
    public static TaxSplit split(BigDecimal taxableValue, BigDecimal gstRate, boolean interState) {
        BigDecimal base = MoneyUtil.scale(taxableValue);
        BigDecimal rate = MoneyUtil.nullSafe(gstRate);

        BigDecimal totalTax = base.multiply(rate)
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);

        BigDecimal cgst = BigDecimal.ZERO.setScale(2);
        BigDecimal sgst = BigDecimal.ZERO.setScale(2);
        BigDecimal igst = BigDecimal.ZERO.setScale(2);

        if (interState) {
            igst = totalTax;
        } else {
            cgst = totalTax.divide(TWO, 2, RoundingMode.HALF_UP);
            // Give any rounding remainder to SGST so cgst + sgst == totalTax exactly.
            sgst = totalTax.subtract(cgst);
        }

        return new TaxSplit(base, cgst, sgst, igst, totalTax, base.add(totalTax));
    }

    /** Line value after a percentage and a flat discount. */
    public static BigDecimal taxableValue(BigDecimal quantity, BigDecimal unitPrice,
                                          BigDecimal discountPercent, BigDecimal discountAmount) {
        BigDecimal gross = MoneyUtil.nullSafe(quantity).multiply(MoneyUtil.nullSafe(unitPrice));
        BigDecimal percentDiscount = gross.multiply(MoneyUtil.nullSafe(discountPercent))
                .divide(HUNDRED, 2, RoundingMode.HALF_UP);
        BigDecimal net = gross.subtract(percentDiscount).subtract(MoneyUtil.nullSafe(discountAmount));
        return net.signum() < 0 ? BigDecimal.ZERO.setScale(2) : MoneyUtil.scale(net);
    }

    /** True when the buyer's state code differs from the seller's. */
    public static boolean isInterState(String sellerStateCode, String buyerStateCode) {
        if (sellerStateCode == null || buyerStateCode == null
                || sellerStateCode.isBlank() || buyerStateCode.isBlank()) {
            return false;
        }
        return !sellerStateCode.trim().equals(buyerStateCode.trim());
    }
}
