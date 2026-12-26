package com.example.reviewsensebackend.ingestion.storage.minio;

import com.example.reviewsensebackend.ingestion.storage.CsvObjectStorage;
import com.example.reviewsensebackend.ingestion.storage.StorageException;
import com.example.reviewsensebackend.ingestion.storage.StorageProperties;
import io.minio.BucketExistsArgs;
import io.minio.MakeBucketArgs;
import io.minio.MinioClient;
import io.minio.PutObjectArgs;
import io.minio.GetObjectArgs;
import io.minio.RemoveObjectArgs;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;

@Component
@ConditionalOnProperty(prefix = "app.storage", name = "provider", havingValue = "minio")
public class MinioCsvObjectStorage implements CsvObjectStorage {
    private static final long PART_SIZE = 10L * 1024 * 1024;

    private final MinioClient client;
    private final StorageProperties.Minio properties;

    public MinioCsvObjectStorage(StorageProperties storageProperties) {
        this.properties = storageProperties.getMinio();
        this.client = MinioClient.builder()
                .endpoint(properties.getEndpoint())
                .credentials(properties.getAccessKey(), properties.getSecretKey())
                .region(properties.getRegion())
                .build();
    }

    @Override
    public void putObject(String objectKey, InputStream input, long size) {
        try {
            ensureBucket();
            client.putObject(PutObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .stream(input, size, PART_SIZE)
                    .contentType("text/csv")
                    .build());
        } catch (Exception exception) {
            throw new StorageException("Could not upload CSV to MinIO", exception);
        }
    }

    @Override
    public InputStream getObject(String objectKey) {
        try {
            return client.getObject(GetObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("Could not read CSV from MinIO", exception);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        try {
            client.removeObject(RemoveObjectArgs.builder()
                    .bucket(properties.getBucket())
                    .object(objectKey)
                    .build());
        } catch (Exception exception) {
            throw new StorageException("Could not remove CSV from MinIO", exception);
        }
    }

    @Override
    public String providerName() {
        return "minio";
    }

    private void ensureBucket() throws Exception {
        if (!client.bucketExists(BucketExistsArgs.builder().bucket(properties.getBucket()).build())) {
            try {
                client.makeBucket(MakeBucketArgs.builder()
                        .bucket(properties.getBucket())
                        .region(properties.getRegion())
                        .build());
            } catch (Exception creationFailure) {
                if (!client.bucketExists(BucketExistsArgs.builder().bucket(properties.getBucket()).build())) {
                    throw creationFailure;
                }
            }
        }
    }
}
