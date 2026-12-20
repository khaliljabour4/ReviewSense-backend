package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.ingestion.dto.response.UploadedFileResponse;

public record UploadResult(
        UploadedFileResponse file,
        boolean created
) {
}
