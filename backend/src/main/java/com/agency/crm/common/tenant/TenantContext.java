package com.agency.crm.common.tenant;

/**
 * Holds the current tenant for the running thread.
 *
 * <p>Set by {@link TenantFilter} for HTTP requests, by the WebSocket channel
 * interceptor for STOMP frames, and explicitly by scheduled jobs that loop over
 * tenants. Always cleared in a finally block.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(Long tenantId) {
        CURRENT.set(tenantId);
    }

    public static Long get() {
        return CURRENT.get();
    }

    public static Long require() {
        Long tenantId = CURRENT.get();
        if (tenantId == null) {
            throw new IllegalStateException("No tenant bound to the current thread");
        }
        return tenantId;
    }

    public static boolean isSet() {
        return CURRENT.get() != null;
    }

    public static void clear() {
        CURRENT.remove();
    }

    /** Runs work for one tenant and restores whatever was bound before. */
    public static <T> T callWith(Long tenantId, java.util.function.Supplier<T> work) {
        Long previous = CURRENT.get();
        CURRENT.set(tenantId);
        try {
            return work.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
        }
    }

    public static void runWith(Long tenantId, Runnable work) {
        callWith(tenantId, () -> {
            work.run();
            return null;
        });
    }
}
