package com.example.reviewsensebackend.reviews.dto;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record ReviewResponseDto(
        UUID id, UUID sourceId, String externalId, String reviewText, String productName,
        Integer rating, OffsetDateTime reviewDate, String language, Instant createdAt,
        ReviewAnalysisDto analysis
) {
    public record ReviewAnalysisDto(
            String sentimentLabel, Double confidence, String modelVersion, List<AspectDto> aspects
    ) {}
    public record AspectDto(String aspect, String sentimentLabel, Double confidence, String snippet) {}
}