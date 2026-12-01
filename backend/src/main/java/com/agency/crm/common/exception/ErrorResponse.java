package com.agency.crm.common.exception;

import java.time.Instant;
import java.util.Map;

/**
 * The single error shape every endpoint returns (blueprint 8.2).
 *
 * <pre>
 * {
 *   "timestamp": "2026-11-27T10:15:30Z",
 *   "status": 400,
 *   "error": "VALIDATION_FAILED",
 *   "message": "Invalid input",
 *   "fields": { "phone": "Invalid mobile number" }
 * }
 * </pre>
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        Map<String, String> fields,
        String path,
        String requestId,
        Long existingId
) {
    public static ErrorResponse of(int status, String error, String message, String path, String requestId) {
        return new ErrorResponse(Instant.now(), status, error, message, null, path, requestId, null);
    }

    public static ErrorResponse of(int status, String error, String message,
                                   Map<String, String> fields, String path, String requestId) {
        return new ErrorResponse(Instant.now(), status, error, message,
                fields == null || fields.isEmpty() ? null : fields, path, requestId, null);
    }

    public ErrorResponse withExistingId(Long id) {
        return new ErrorResponse(timestamp, status, error, message, fields, path, requestId, id);
    }
}
