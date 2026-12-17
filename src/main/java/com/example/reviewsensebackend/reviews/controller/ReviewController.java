package com.example.reviewsensebackend.reviews.controller;

import com.example.reviewsensebackend.reviews.dto.ReviewResponseDto;
import com.example.reviewsensebackend.reviews.service.ReviewService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewController {

    private final ReviewService reviewService;

    public ReviewController(ReviewService reviewService) {
        this.reviewService = reviewService;
    }

    @GetMapping
    public ResponseEntity<Page<ReviewResponseDto>> listReviews(
            @RequestParam(required = false) UUID sourceId,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            Pageable pageable) {
        UUID tenantId = getTenantId(); // TODO: Replace with Khalil's security context
        return ResponseEntity.ok(reviewService.searchReviews(tenantId, sourceId, language, minRating, maxRating, pageable));
    }

    @GetMapping("/{reviewId}")
    public ResponseEntity<ReviewResponseDto> getReview(@PathVariable UUID reviewId) {
        UUID tenantId = getTenantId();
        return ResponseEntity.ok(reviewService.getReview(tenantId, reviewId));
    }

    private UUID getTenantId() {
        // PLACEHOLDER: Khalil will provide this in his security module
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}