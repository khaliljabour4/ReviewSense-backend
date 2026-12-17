package com.example.reviewsensebackend.reviews.dto;

import java.util.List;

public record ImportResult(
        int acceptedCount,
        int duplicateCount,
        int rejectedCount,
        List<RejectedItem> rejectedItems
) {
    public record RejectedItem(int inputIndex, String reasonCode, String message) {}
}