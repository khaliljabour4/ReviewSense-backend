package com.example.reviewsensebackend.ingestion.storage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.UUID;

@Component
@ConditionalOnProperty(prefix = "reviewsense.storage", name = "type", havingValue = "local", matchIfMissing = true)
public class LocalFileStorageAdapter implements FileStoragePort {

    private final Path baseDir;

    public LocalFileStorageAdapter(
            @Value("${reviewsense.storage.local.base-dir:${java.io.tmpdir}/reviewsense-storage}") String baseDir
    ) {
        this.baseDir = Paths.get(baseDir).toAbsolutePath().normalize();
    }

    @Override
    public String put(UUID tenantId, UUID sourceId, UUID fileId, String filename, byte[] content, String contentType) {
        String sanitized = StorageKeys.sanitizeFilename(filename);
        String objectKey = StorageKeys.objectKey(tenantId, sourceId, fileId, sanitized);
        Path target = resolve(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            return objectKey;
        } catch (IOException exception) {
            throw new StorageException("Failed to store file object", exception);
        }
    }

    @Override
    public byte[] get(String objectKey) {
        Path target = resolve(objectKey);
        try {
            if (!Files.exists(target)) {
                throw new StorageException("Stored file object does not exist");
            }
            return Files.readAllBytes(target);
        } catch (IOException exception) {
            throw new StorageException("Failed to read file object", exception);
        }
    }

    @Override
    public void delete(String objectKey) {
        Path target = resolve(objectKey);
        try {
            Files.deleteIfExists(target);
        } catch (IOException exception) {
            throw new StorageException("Failed to delete file object", exception);
        }
    }

    private Path resolve(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new StorageException("Invalid object key");
        }
        Path resolved = baseDir.resolve(objectKey).normalize();
        if (!resolved.startsWith(baseDir)) {
            throw new StorageException("Invalid object key");
        }
        return resolved;
    }
}
