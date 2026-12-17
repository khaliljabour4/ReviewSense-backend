package com.example.reviewsensebackend.reviews.service;

import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;
import com.example.reviewsensebackend.reviews.dto.ImportResult;

import java.util.List;
import java.util.UUID;

public interface ReviewImportService {
    ImportResult importReviews(UUID tenantId, UUID sourceId, List<CanonicalReviewDto> reviews);
}
