package com.agency.crm.system.service;

import java.io.InputStream;

/**
 * Storage behind an interface so V2 can swap local disk for S3 without touching
 * callers (blueprint 1.1: "code mein StorageService... interface rakhenge").
 */
public interface StorageService {

    /** Writes the bytes and returns the storage key to persist on file_uploads. */
    String store(InputStream content, String storageKey);

    InputStream read(String storageKey);

    boolean exists(String storageKey);

    void delete(String storageKey);

    long size(String storageKey);

    /** Builds a tenant-partitioned, unguessable key: {tenant}/{category}/{yyyy}/{MM}/{uuid}.{ext} */
    String buildKey(Long tenantId, String category, String extension);

    String providerName();
}
