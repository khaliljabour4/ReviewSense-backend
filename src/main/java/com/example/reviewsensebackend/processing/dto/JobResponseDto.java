package com.example.reviewsensebackend.processing.dto;

import java.time.Instant;
import java.util.UUID;

public record JobResponseDto(
        UUID id, String jobType, String status, int totalItems, int processedItems,
        int failedItems, boolean retryable, String errorSummary, Instant createdAt,
        Instant startedAt, Instant completedAt
) {}