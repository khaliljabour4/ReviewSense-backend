package com.example.reviewsensebackend.reviews.service;

import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;
import com.example.reviewsensebackend.reviews.dto.ImportResult;
import com.example.reviewsensebackend.reviews.dto.ReviewResponseDto;
import com.example.reviewsensebackend.reviews.entity.Review;
import com.example.reviewsensebackend.reviews.repository.ReviewAnalysisRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class ReviewService implements ReviewImportService{

    private final ReviewRepository reviewRepository;
    private final ReviewAnalysisRepository analysisRepository;

    public ReviewService(ReviewRepository reviewRepository, ReviewAnalysisRepository analysisRepository) {
        this.reviewRepository = reviewRepository;
        this.analysisRepository = analysisRepository;
    }
    @Override
    @Transactional
    public ImportResult importReviews(UUID tenantId, UUID sourceId, List<CanonicalReviewDto> reviews) {
        int accepted = 0, duplicates = 0, rejected = 0;
        List<ImportResult.RejectedItem> rejectedItems = new ArrayList<>();

        for (int i = 0; i < reviews.size(); i++) {
            CanonicalReviewDto dto = reviews.get(i);
            if (dto.reviewText() == null || dto.reviewText().isBlank()) {
                rejected++;
                rejectedItems.add(new ImportResult.RejectedItem(i, "EMPTY_TEXT", "reviewText is required"));
                continue;
            }

            String contentHash = calculateHash(dto.reviewText(), dto.reviewDate(), sourceId);
            boolean isDuplicate = dto.externalId() != null && !dto.externalId().isBlank() ?
                    reviewRepository.existsByTenantIdAndSourceIdAndExternalId(tenantId, sourceId, dto.externalId()) :
                    reviewRepository.existsByTenantIdAndSourceIdAndContentHash(tenantId, sourceId, contentHash);

            if (isDuplicate) {
                duplicates++;
                continue;
            }

            Review r = new Review();
            r.setTenantId(tenantId);
            r.setSourceId(sourceId);
            r.setExternalId(dto.externalId());
            r.setContentHash(contentHash);
            r.setReviewText(dto.reviewText());
            r.setProductName(dto.productName());
            r.setRating(dto.rating());
            r.setReviewDate(dto.reviewDate());
            r.setLanguage(dto.language());
            reviewRepository.save(r);
            accepted++;
        }
        return new ImportResult(accepted, duplicates, rejected, rejectedItems);
    }

    @Transactional(readOnly = true)
    public Page<ReviewResponseDto> searchReviews(UUID tenantId, UUID sourceId, String language, Integer minRating, Integer maxRating, Pageable pageable) {
        return reviewRepository.search(tenantId, sourceId, language, minRating, maxRating, pageable)
                .map(this::mapToDto);
    }

    @Transactional(readOnly = true)
    public ReviewResponseDto getReview(UUID tenantId, UUID reviewId) {
        Review review = reviewRepository.findByIdAndTenantId(reviewId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Review not found"));
        return mapToDto(review);
    }

    private ReviewResponseDto mapToDto(Review review) {
        var analysis = analysisRepository.findByReviewId(review.getId()).orElse(null);
        ReviewResponseDto.ReviewAnalysisDto analysisDto = null;

        if (analysis != null) {
            analysisDto = new ReviewResponseDto.ReviewAnalysisDto(
                    analysis.getSentimentLabel().name(), analysis.getConfidence(), analysis.getModelVersion(),
                    analysis.getAspects().stream().map(a -> new ReviewResponseDto.AspectDto(
                            a.getAspect(), a.getSentimentLabel().name(), a.getConfidence(), a.getSnippet()
                    )).collect(Collectors.toList())
            );
        }

        return new ReviewResponseDto(
                review.getId(), review.getSourceId(), review.getExternalId(), review.getReviewText(), review.getProductName(),
                review.getRating(), review.getReviewDate(), review.getLanguage(), review.getCreatedAt(), analysisDto
        );
    }

    private String calculateHash(String text, java.time.OffsetDateTime date, UUID sourceId) {
        try {
            String normalized = text.trim().toLowerCase() + "|" + (date != null ? date.toString() : "null") + "|" + sourceId;
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(normalized.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new RuntimeException("Failed to hash content", e);
        }
    }
}