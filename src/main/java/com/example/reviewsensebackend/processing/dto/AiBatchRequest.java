package com.example.reviewsensebackend.processing.dto;

import java.util.List;

public record AiBatchRequest(List<AiReviewItem> items) {
    public record AiReviewItem(String reviewId, String text, String languageHint) {}
}