package com.example.reviewsensebackend.ingestion.dto.response;

import java.time.Instant;
import java.util.UUID;

public record IngestionJobResponse(
        UUID id,
        UUID uploadedFileId,
        UUID sourceId,
        String status,
        int receivedCount,
        int acceptedCount,
        int rejectedCount,
        int duplicateCount,
        String errorCode,
        String errorMessage,
        Instant startedAt,
        Instant completedAt,
        Instant createdAt,
        Instant updatedAt
) {
}
