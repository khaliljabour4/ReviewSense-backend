package com.example.reviewsensebackend.ingestion.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LocalFileStorageAdapterTest {

    @TempDir
    Path tempDir;

    @Test
    void storesReadsAndDeletesTenantScopedObject() {
        LocalFileStorageAdapter adapter = new LocalFileStorageAdapter(tempDir.toString());
        UUID tenantId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        UUID fileId = UUID.randomUUID();
        byte[] content = "review_text\nhello\n".getBytes(StandardCharsets.UTF_8);

        String key = adapter.put(tenantId, sourceId, fileId, "../../reviews export.csv", content, "text/csv");

        assertEquals(
                "tenants/" + tenantId + "/sources/" + sourceId + "/uploads/" + fileId + "/reviews_export.csv",
                key
        );
        Path stored = tempDir.resolve(key);
        assertTrue(Files.exists(stored));
        assertArrayEquals(content, adapter.get(key));

        adapter.delete(key);
        assertFalse(Files.exists(stored));
        assertThrows(StorageException.class, () -> adapter.get(key));
    }

    @Test
    void rejectsKeysEscapingTheBaseDirectory() {
        LocalFileStorageAdapter adapter = new LocalFileStorageAdapter(tempDir.toString());

        assertThrows(StorageException.class, () -> adapter.get("../outside.txt"));
        assertThrows(StorageException.class, () -> adapter.get(""));
        assertThrows(StorageException.class, () -> adapter.get(null));
        assertThrows(StorageException.class, () -> adapter.get("tenants/../../outside.txt"));
    }

    @Test
    void sanitizesUnsafeFilenames() {
        assertEquals("evil_name_.csv", StorageKeys.sanitizeFilename("..\\..\\evil name?.csv"));
        assertEquals("passwd", StorageKeys.sanitizeFilename("../../etc/passwd"));
        assertEquals("hidden.csv", StorageKeys.sanitizeFilename(".hidden.csv"));
        assertEquals("file", StorageKeys.sanitizeFilename(""));
        assertEquals("file", StorageKeys.sanitizeFilename(null));
        assertEquals("report-2026_11.csv", StorageKeys.sanitizeFilename("dir/report-2026_11.csv"));
        assertEquals("_aux.csv", StorageKeys.sanitizeFilename("aux.csv"));
    }
}
