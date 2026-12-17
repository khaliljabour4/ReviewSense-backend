package com.example.reviewsensebackend.processing.entity;

public enum ProcessingErrorReason {
    AI_UNAVAILABLE,
    AI_TIMEOUT,
    AI_INVALID_RESPONSE,
    INVALID_REVIEW,
    UNKNOWN
}