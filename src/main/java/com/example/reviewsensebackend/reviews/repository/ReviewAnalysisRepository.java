package com.example.reviewsensebackend.reviews.repository;

import com.example.reviewsensebackend.reviews.entity.ReviewAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface ReviewAnalysisRepository extends JpaRepository<ReviewAnalysis, UUID> {
    Optional<ReviewAnalysis> findByReviewId(UUID reviewId);
}