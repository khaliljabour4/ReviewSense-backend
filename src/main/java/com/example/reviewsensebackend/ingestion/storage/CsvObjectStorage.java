package com.example.reviewsensebackend.ingestion.storage;

import java.io.InputStream;

public interface CsvObjectStorage {
    void putObject(String objectKey, InputStream input, long size);

    InputStream getObject(String objectKey);

    void deleteObject(String objectKey);

    String providerName();
}
