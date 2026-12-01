package com.agency.crm.common.web;

/** Small reply for actions that only need to confirm success. */
public record ActionResponse(boolean success, String message, Long id) {

    public static ActionResponse ok(String message) {
        return new ActionResponse(true, message, null);
    }

    public static ActionResponse ok(String message, Long id) {
        return new ActionResponse(true, message, id);
    }
}
