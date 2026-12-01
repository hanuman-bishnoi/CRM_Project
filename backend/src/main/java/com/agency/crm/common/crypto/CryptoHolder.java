package com.agency.crm.common.crypto;

/**
 * Bridge so JPA attribute converters, which Hibernate instantiates outside the
 * Spring context, can reach {@link CryptoService}. Registered once at startup.
 */
public final class CryptoHolder {

    private static volatile CryptoService instance;

    private CryptoHolder() {
    }

    static void register(CryptoService service) {
        instance = service;
    }

    public static CryptoService service() {
        CryptoService service = instance;
        if (service == null) {
            throw new IllegalStateException(
                    "CryptoService is not initialised yet; encrypted columns cannot be read or written");
        }
        return service;
    }

    public static boolean isReady() {
        return instance != null;
    }
}
