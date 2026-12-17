package com.example.reviewsensebackend.processing.repository;

import com.example.reviewsensebackend.processing.entity.ProcessingJobReview;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ProcessingJobReviewRepository extends JpaRepository<ProcessingJobReview, UUID> {
    List<ProcessingJobReview> findByJobId(UUID jobId);
}