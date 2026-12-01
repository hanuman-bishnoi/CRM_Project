package com.agency.crm.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Map;

/**
 * Something unique already exists. Carries the existing record's id so the UI
 * can link straight to it (blueprint test case: duplicate lead phone must return
 * an error plus a link to the existing lead).
 */
@Getter
public class DuplicateException extends ApiException {

    private final Long existingId;

    public DuplicateException(String message, String field, Object value, Long existingId) {
        super(HttpStatus.CONFLICT, "DUPLICATE", message,
                Map.of(field, String.valueOf(value)));
        this.existingId = existingId;
    }

    public DuplicateException(String message) {
        super(HttpStatus.CONFLICT, "DUPLICATE", message);
        this.existingId = null;
    }
}
