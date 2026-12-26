package com.example.reviewsensebackend.analytics.dto;

import com.example.reviewsensebackend.reviews.dto.ReviewResponseDto;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record DashboardOverview(
        UUID workspaceId,
        long totalReviews,
        long analyzedReviews,
        Double averageRating,
        Map<String, Long> sentimentBreakdown,
        List<ReviewResponseDto> recentReviews
) {}
