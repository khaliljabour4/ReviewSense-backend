package com.example.reviewsensebackend.ingestion.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import java.util.List;

public record SaveMappingRequest(
        @NotNull @NotEmpty List<@Valid MappingEntryRequest> mappings
) {
    public record MappingEntryRequest(
            String sourceColumn,
            String targetField
    ) {
    }
}
