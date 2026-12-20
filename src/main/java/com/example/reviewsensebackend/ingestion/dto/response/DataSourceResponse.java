package com.example.reviewsensebackend.ingestion.dto.response;

import java.time.Instant;
import java.util.UUID;

public record DataSourceResponse(
        UUID id,
        String name,
        String type,
        String description,
        Instant createdAt,
        Instant updatedAt
) {
}
