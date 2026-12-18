package com.example.reviewsensebackend.processing.entity;

public enum ProcessingStatus {
    PENDING,
    RUNNING,
    QUEUED,
    PROCESSING,
    COMPLETED,
    PARTIALLY_COMPLETED,
    FAILED,
    CANCELLED
}
