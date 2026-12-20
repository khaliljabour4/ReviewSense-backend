package com.example.reviewsensebackend.ingestion.entity;

/**
 * JSON payload stored in uploaded_file.detected_columns for a single normalized source column.
 */
public record DetectedColumn(
        int index,
        String name,
        String inferredType
) {
}
