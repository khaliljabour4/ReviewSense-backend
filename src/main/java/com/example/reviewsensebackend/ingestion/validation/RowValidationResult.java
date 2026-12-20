package com.example.reviewsensebackend.ingestion.validation;

import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;

public record RowValidationResult(
        CanonicalReviewDto canonicalReview,
        RowReasonCode reasonCode,
        String message
) {
    public static RowValidationResult valid(CanonicalReviewDto dto) {
        return new RowValidationResult(dto, null, null);
    }

    public static RowValidationResult rejected(RowReasonCode reasonCode, String message) {
        return new RowValidationResult(null, reasonCode, message);
    }

    public boolean valid() {
        return canonicalReview != null;
    }
}
