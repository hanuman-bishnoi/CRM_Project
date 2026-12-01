package com.agency.crm.common.util;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;

/** Indian money formatting and the amount-in-words line GST invoices need. */
public final class MoneyUtil {

    private static final String[] ONES = {
            "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine", "Ten",
            "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen", "Seventeen",
            "Eighteen", "Nineteen"};
    private static final String[] TENS = {
            "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"};

    private MoneyUtil() {
    }

    public static BigDecimal scale(BigDecimal value) {
        return value == null ? BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP)
                : value.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal nullSafe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 125000 -> "1,25,000.00" (lakh grouping, as the blueprint requires). */
    public static String formatIndian(BigDecimal value) {
        BigDecimal amount = scale(value);
        DecimalFormat format = new DecimalFormat("#,##,##0.00");
        return format.format(amount);
    }

    /** Rounds to the nearest rupee and returns the difference as the round-off line. */
    public static BigDecimal roundOff(BigDecimal total) {
        BigDecimal rounded = total.setScale(0, RoundingMode.HALF_UP);
        return rounded.subtract(total).setScale(2, RoundingMode.HALF_UP);
    }

    /** "One Thousand Two Hundred Thirty Four Rupees and Fifty Paise Only". */
    public static String inWords(BigDecimal value) {
        BigDecimal amount = scale(value);
        long rupees = amount.longValue();
        int paise = amount.subtract(BigDecimal.valueOf(rupees))
                .multiply(BigDecimal.valueOf(100))
                .setScale(0, RoundingMode.HALF_UP)
                .intValue();

        StringBuilder words = new StringBuilder();
        if (rupees == 0) {
            words.append("Zero");
        } else {
            words.append(convert(rupees).trim());
        }
        words.append(" Rupees");
        if (paise > 0) {
            words.append(" and ").append(convert(paise).trim()).append(" Paise");
        }
        return words.append(" Only").toString();
    }

    private static String convert(long number) {
        if (number == 0) {
            return "";
        }
        if (number < 20) {
            return ONES[(int) number] + " ";
        }
        if (number < 100) {
            return TENS[(int) number / 10] + " " + convert(number % 10);
        }
        if (number < 1_000) {
            return ONES[(int) number / 100] + " Hundred " + convert(number % 100);
        }
        if (number < 100_000) {
            return convert(number / 1_000) + "Thousand " + convert(number % 1_000);
        }
        if (number < 10_000_000) {
            return convert(number / 100_000) + "Lakh " + convert(number % 100_000);
        }
        return convert(number / 10_000_000) + "Crore " + convert(number % 10_000_000);
    }
}
