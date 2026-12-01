package com.agency.crm.common.util;

import java.time.LocalDate;

/**
 * Indian financial year helper: 1 April to 31 March.
 *
 * <p>Invoice numbers are sequential per financial year, e.g.
 * {@code INV/26-27/000123}.
 */
public final class FinancialYear {

    private FinancialYear() {
    }

    /** "26-27" for any date between 1 Apr 2026 and 31 Mar 2027. */
    public static String code(LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        int endYear = startYear + 1;
        return "%02d-%02d".formatted(startYear % 100, endYear % 100);
    }

    public static String current() {
        return code(LocalDate.now());
    }

    public static LocalDate startOf(LocalDate date) {
        int startYear = date.getMonthValue() >= 4 ? date.getYear() : date.getYear() - 1;
        return LocalDate.of(startYear, 4, 1);
    }

    public static LocalDate endOf(LocalDate date) {
        return startOf(date).plusYears(1).minusDays(1);
    }

    /** INV/26-27/000123 */
    public static String invoiceNumber(String prefix, String financialYear, long sequence) {
        return "%s/%s/%06d".formatted(prefix == null ? "INV" : prefix, financialYear, sequence);
    }
}
