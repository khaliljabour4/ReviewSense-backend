package com.example.reviewsensebackend.ingestion.dto.response;

import java.util.List;
import java.util.UUID;

public record ColumnMappingResponse(
        UUID fileId,
        List<MappingItem> mappings
) {
    public record MappingItem(
            String sourceColumn,
            String targetField,
            boolean required
    ) {
    }
}
