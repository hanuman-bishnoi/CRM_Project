package com.agency.crm.auth.service;

import com.agency.crm.common.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Password rules from blueprint 7.1: min 8 chars with upper, lower, number and special. */
public final class PasswordPolicy {

    private static final int MIN_LENGTH = 8;
    private static final int MAX_LENGTH = 72; // BCrypt truncates beyond 72 bytes

    private static final Set<String> COMMON = Set.of(
            "password", "password1", "password@123", "admin@123", "admin123",
            "12345678", "qwerty123", "welcome1", "letmein1", "india@123");

    private PasswordPolicy() {
    }

    public static void validate(String password) {
        List<String> problems = problems(password);
        if (!problems.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PASSWORD_POLICY",
                    "Password does not meet the policy", Map.of("newPassword", String.join("; ", problems)));
        }
    }

    public static List<String> problems(String password) {
        List<String> problems = new ArrayList<>();
        if (password == null || password.isBlank()) {
            problems.add("Password is required");
            return problems;
        }
        if (password.length() < MIN_LENGTH) {
            problems.add("At least " + MIN_LENGTH + " characters");
        }
        if (password.length() > MAX_LENGTH) {
            problems.add("At most " + MAX_LENGTH + " characters");
        }
        if (password.chars().noneMatch(Character::isUpperCase)) {
            problems.add("One uppercase letter");
        }
        if (password.chars().noneMatch(Character::isLowerCase)) {
            problems.add("One lowercase letter");
        }
        if (password.chars().noneMatch(Character::isDigit)) {
            problems.add("One number");
        }
        if (password.chars().noneMatch(character -> !Character.isLetterOrDigit(character)
                && !Character.isWhitespace(character))) {
            problems.add("One special character");
        }
        if (COMMON.contains(password.toLowerCase())) {
            problems.add("This password is too common");
        }
        return problems;
    }

    public static boolean isAcceptable(String password) {
        return problems(password).isEmpty();
    }
}
