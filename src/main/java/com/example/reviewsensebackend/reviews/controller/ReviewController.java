package com.example.reviewsensebackend.reviews.controller;

import com.example.reviewsensebackend.reviews.dto.ReviewResponseDto;
import com.example.reviewsensebackend.reviews.service.ReviewService;
import com.example.reviewsensebackend.workspaces.service.WorkspaceService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/reviews")
public class ReviewController {

    private final ReviewService reviewService;
    private final WorkspaceService workspaceService;

    public ReviewController(ReviewService reviewService, WorkspaceService workspaceService) {
        this.reviewService = reviewService;
        this.workspaceService = workspaceService;
    }

    @GetMapping
    public ResponseEntity<Page<ReviewResponseDto>> listReviews(
            Authentication auth,
            @RequestParam UUID workspaceId,
            @RequestParam(required = false) UUID sourceId,
            @RequestParam(required = false) String language,
            @RequestParam(required = false) Integer minRating,
            @RequestParam(required = false) Integer maxRating,
            Pageable pageable) {
        UUID ownedWorkspace = workspaceService.getOwned(workspaceId, auth.getName()).getId();
        return ResponseEntity.ok(reviewService.searchReviews(
                ownedWorkspace, sourceId, language, minRating, maxRating, pageable));
    }

    @GetMapping("/{reviewId}")
    public ResponseEntity<ReviewResponseDto> getReview(Authentication auth, @PathVariable UUID reviewId,
                                                        @RequestParam UUID workspaceId) {
        UUID ownedWorkspace = workspaceService.getOwned(workspaceId, auth.getName()).getId();
        return ResponseEntity.ok(reviewService.getReview(ownedWorkspace, reviewId));
    }
}