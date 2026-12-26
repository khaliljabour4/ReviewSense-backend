package com.example.reviewsensebackend.ingestion.storage.local;

import com.example.reviewsensebackend.ingestion.storage.CsvObjectStorage;
import com.example.reviewsensebackend.ingestion.storage.StorageException;
import com.example.reviewsensebackend.ingestion.storage.StorageProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

@Component
@ConditionalOnProperty(prefix = "app.storage", name = "provider", havingValue = "local", matchIfMissing = true)
public class LocalCsvObjectStorage implements CsvObjectStorage {
    private final Path root;

    public LocalCsvObjectStorage(StorageProperties properties) {
        this.root = Path.of(properties.getLocal().getDirectory()).toAbsolutePath().normalize();
    }

    @Override
    public void putObject(String objectKey, InputStream input, long size) {
        Path target = resolve(objectKey);
        try {
            Files.createDirectories(target.getParent());
            Files.copy(input, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            throw new StorageException("Could not store uploaded CSV", exception);
        }
    }

    @Override
    public InputStream getObject(String objectKey) {
        try {
            return Files.newInputStream(resolve(objectKey));
        } catch (IOException exception) {
            throw new StorageException("Could not read stored CSV", exception);
        }
    }

    @Override
    public void deleteObject(String objectKey) {
        try {
            Files.deleteIfExists(resolve(objectKey));
        } catch (IOException exception) {
            throw new StorageException("Could not remove stored CSV", exception);
        }
    }

    @Override
    public String providerName() {
        return "local";
    }

    private Path resolve(String objectKey) {
        Path path = root.resolve(objectKey).normalize();
        if (!path.startsWith(root)) {
            throw new IllegalArgumentException("Invalid object key");
        }
        return path;
    }
}
