package com.example.reviewsensebackend.ingestion.storage;

import java.util.UUID;

/**
 * Storage boundary for uploaded ingestion files. Keys are always generated server-side.
 */
public interface FileStoragePort {

    /**
     * Stores the bytes and returns the generated tenant-scoped object key.
     */
    String put(UUID tenantId, UUID sourceId, UUID fileId, String filename, byte[] content, String contentType);

    byte[] get(String objectKey);

    void delete(String objectKey);
}
