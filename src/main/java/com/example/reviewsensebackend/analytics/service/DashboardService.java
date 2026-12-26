package com.example.reviewsensebackend.analytics.service;

import com.example.reviewsensebackend.analytics.dto.DashboardOverview;
import com.example.reviewsensebackend.reviews.dto.ReviewResponseDto;
import com.example.reviewsensebackend.reviews.entity.SentimentLabel;
import com.example.reviewsensebackend.reviews.repository.ReviewAnalysisRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import com.example.reviewsensebackend.reviews.service.ReviewService;
import com.example.reviewsensebackend.workspaces.service.WorkspaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DashboardService {
    private final WorkspaceService workspaceService;
    private final ReviewRepository reviewRepository;
    private final ReviewAnalysisRepository analysisRepository;
    private final ReviewService reviewService;

    @Transactional(readOnly = true)
    public DashboardOverview overview(UUID workspaceId, String email) {
        workspaceService.getOwned(workspaceId, email);
        var reviews = reviewRepository.findByTenantId(workspaceId);
        Map<String, Long> breakdown = new LinkedHashMap<>();
        for (SentimentLabel label : SentimentLabel.values()) breakdown.put(label.name(), 0L);
        long analyzed = 0;
        for (var review : reviews) {
            var analysis = analysisRepository.findByReviewId(review.getId()).orElse(null);
            if (analysis != null) {
                analyzed++;
                breakdown.compute(analysis.getSentimentLabel().name(), (key, count) -> count + 1);
            }
        }
        double ratingTotal = reviews.stream().filter(review -> review.getRating() != null)
                .mapToInt(review -> review.getRating()).sum();
        long ratedCount = reviews.stream().filter(review -> review.getRating() != null).count();
        Double average = ratedCount == 0 ? null : ratingTotal / ratedCount;
        var recent = reviewRepository.search(workspaceId, null, null, null, null,
                PageRequest.of(0, 5, Sort.by(Sort.Direction.DESC, "createdAt")))
                .map(review -> reviewService.getReview(workspaceId, review.getId())).getContent();
        return new DashboardOverview(workspaceId, reviews.size(), analyzed, average, breakdown, recent);
    }
}
