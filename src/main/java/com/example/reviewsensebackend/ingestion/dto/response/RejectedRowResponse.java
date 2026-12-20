package com.example.reviewsensebackend.ingestion.dto.response;

import java.time.Instant;

public record RejectedRowResponse(
        int rowNumber,
        String reasonCode,
        String reasonMessage,
        String rawRow,
        Instant createdAt
) {
}
