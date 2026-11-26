package com.example.reviewsensebackend.processing.dto;

import java.time.Instant;
import java.util.List;

public record AiBatchResponse(List<AiReviewResult> results) {
    public record AiReviewResult(
            String reviewId, String sentimentLabel, Double confidence, String language,
            String modelVersion, Instant processedAt, List<AiAspectResult> aspects
    ) {}
    public record AiAspectResult(String aspect, String sentimentLabel, Double confidence, String snippet) {}
}