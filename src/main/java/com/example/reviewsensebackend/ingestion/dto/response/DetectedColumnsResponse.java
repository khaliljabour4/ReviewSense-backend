package com.example.reviewsensebackend.ingestion.dto.response;

import java.util.List;
import java.util.UUID;

public record DetectedColumnsResponse(
        UUID fileId,
        String encoding,
        String delimiter,
        List<DetectedColumnResponse> columns,
        List<List<String>> sampleRows,
        int sampleRowCount,
        int sampleLimit,
        boolean truncated
) {
    public record DetectedColumnResponse(
            int index,
            String name,
            String inferredType
    ) {
    }
}
