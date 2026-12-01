package com.agency.crm.common.crypto;

/** Masks PII before it reaches logs or audit payloads (blueprint 7.4). */
public final class PiiMasker {

    private PiiMasker() {
    }

    /** 9876543210 -> 98XXXXXX10 */
    public static String phone(String phone) {
        if (phone == null || phone.length() < 6) {
            return phone == null ? null : "XXXXXX";
        }
        String digits = phone.replaceAll("\\D", "");
        if (digits.length() < 6) {
            return "XXXXXX";
        }
        String head = digits.substring(0, 2);
        String tail = digits.substring(digits.length() - 2);
        return head + "X".repeat(digits.length() - 4) + tail;
    }

    /** ramesh.kumar@example.com -> r***r@example.com */
    public static String email(String email) {
        if (email == null || !email.contains("@")) {
            return email == null ? null : "***";
        }
        String[] parts = email.split("@", 2);
        String local = parts[0];
        if (local.length() <= 2) {
            return "**@" + parts[1];
        }
        return local.charAt(0) + "***" + local.charAt(local.length() - 1) + "@" + parts[1];
    }

    /** ABCDE1234F -> XXXXXX234F */
    public static String identifier(String value) {
        if (value == null || value.length() <= 4) {
            return value == null ? null : "XXXX";
        }
        return "X".repeat(value.length() - 4) + value.substring(value.length() - 4);
    }

    public static String bankAccount(String value) {
        return identifier(value);
    }
}
