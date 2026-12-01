package com.agency.crm.common.exception;

import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * A rule in the service layer said no: clock-in twice in a day, leave beyond
 * balance, Rx-only medicine without an approved prescription, expired batch, and
 * so on. Always 409 so clients can tell it apart from input validation (400).
 */
public class BusinessRuleException extends ApiException {

    public BusinessRuleException(String message) {
        super(HttpStatus.CONFLICT, "BUSINESS_RULE_VIOLATED", message);
    }

    public BusinessRuleException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }

    public BusinessRuleException(String errorCode, String message, Map<String, String> fields) {
        super(HttpStatus.CONFLICT, errorCode, message, fields);
    }
}
