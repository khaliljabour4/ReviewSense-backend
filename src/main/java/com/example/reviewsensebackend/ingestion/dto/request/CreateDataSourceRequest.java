package com.example.reviewsensebackend.ingestion.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateDataSourceRequest(
        @NotBlank @Size(max = 150) String name,
        @NotBlank String type,
        @Size(max = 500) String description
) {
}
