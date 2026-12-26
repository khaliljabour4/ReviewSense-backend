package com.example.reviewsensebackend.reviews.repository;

import com.example.reviewsensebackend.reviews.entity.ReviewAnalysis;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

public interface ReviewAnalysisRepository extends JpaRepository<ReviewAnalysis, UUID> {
    Optional<ReviewAnalysis> findByReviewId(UUID reviewId);

    @Query("""
        select count(a) from ReviewAnalysis a
        where a.reviewId in (
            select r.id from Review r where r.tenantId in :workspaceIds
        )
        """)
    long countForWorkspaceIds(@Param("workspaceIds") Collection<UUID> workspaceIds);
}