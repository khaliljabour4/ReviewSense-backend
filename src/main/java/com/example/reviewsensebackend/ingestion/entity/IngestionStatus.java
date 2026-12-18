package com.example.reviewsensebackend.ingestion.entity;

public enum IngestionStatus {
    PENDING,
    VALIDATING,
    PROCESSING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED
}
