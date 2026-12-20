package com.example.reviewsensebackend.ingestion.dto.response;

import java.time.Instant;
import java.util.UUID;

public record UploadedFileResponse(
        UUID id,
        UUID sourceId,
        String originalFilename,
        String mimeType,
        Long sizeBytes,
        String checksum,
        String encoding,
        String delimiter,
        String status,
        Instant uploadedAt,
        UUID latestJobId,
        Instant createdAt,
        Instant updatedAt
) {
}
