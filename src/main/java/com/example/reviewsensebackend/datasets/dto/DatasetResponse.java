package com.example.reviewsensebackend.datasets.dto;

import com.example.reviewsensebackend.datasets.entity.Dataset;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvReviewParser;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DatasetResponse(
        UUID id,
        UUID workspaceId,
        String name,
        String fileName,
        String status,
        List<String> headers,
        Map<String, String> mapping,
        int rowCount,
        int processedRows,
        int acceptedReviews,
        int rejectedRows,
        String error,
        Instant createdAt,
        Instant updatedAt
) {
    public static DatasetResponse from(Dataset dataset, ObjectMapper mapper) {
        try {
            return new DatasetResponse(dataset.getId(), dataset.getWorkspaceId(), dataset.getName(),
                    dataset.getFileName(), dataset.getStatus().name(),
                    mapper.readValue(dataset.getHeadersJson(), new TypeReference<>() {}),
                    mapper.readValue(dataset.getMappingJson(), new TypeReference<>() {}),
                    dataset.getRowCount(), dataset.getProcessedRows(), dataset.getAcceptedReviews(),
                    dataset.getRejectedRows(), dataset.getError(), dataset.getCreatedAt(), dataset.getUpdatedAt());
        } catch (Exception exception) {
            throw new IllegalStateException("Stored dataset metadata is invalid", exception);
        }
    }
}
