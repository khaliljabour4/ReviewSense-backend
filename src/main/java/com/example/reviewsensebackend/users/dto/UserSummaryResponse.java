package com.example.reviewsensebackend.users.dto;

import java.util.UUID;

public record UserSummaryResponse(
        UUID id,
        String firstName,
        String lastName,
        String companyName,
        String email,
        long workspaceCount,
        long datasetCount,
        long reviewCount,
        long analysisCount,
        String storageProvider
) {}
