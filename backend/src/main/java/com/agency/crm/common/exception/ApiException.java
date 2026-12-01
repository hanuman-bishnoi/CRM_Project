package com.agency.crm.common.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.Map;

/** Base class for every error this application raises deliberately. */
@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final Map<String, String> fields;

    public ApiException(HttpStatus status, String errorCode, String message) {
        this(status, errorCode, message, Map.of());
    }

    public ApiException(HttpStatus status, String errorCode, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.fields = fields == null ? Map.of() : fields;
    }
}
