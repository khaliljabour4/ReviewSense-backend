package com.example.reviewsensebackend.reviews.dto;

import java.time.OffsetDateTime;

public record CanonicalReviewDto(
        String reviewText,
        Integer rating,
        OffsetDateTime reviewDate,
        String externalId,
        String language,
        String productName
) {}