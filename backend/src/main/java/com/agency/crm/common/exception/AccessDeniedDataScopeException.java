package com.agency.crm.common.exception;

import org.springframework.http.HttpStatus;

/**
 * The caller has the permission but not the data: a telecaller opening someone
 * else's lead, a team leader reaching outside their team. Deliberately a plain
 * 403 with no record detail, so it cannot be used to probe for ids (IDOR).
 */
public class AccessDeniedDataScopeException extends ApiException {

    public AccessDeniedDataScopeException() {
        super(HttpStatus.FORBIDDEN, "ACCESS_DENIED", "You do not have access to this record");
    }

    public AccessDeniedDataScopeException(String message) {
        super(HttpStatus.FORBIDDEN, "ACCESS_DENIED", message);
    }
}
