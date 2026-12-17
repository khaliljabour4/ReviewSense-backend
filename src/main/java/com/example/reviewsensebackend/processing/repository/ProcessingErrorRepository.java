package com.example.reviewsensebackend.processing.repository;

import com.example.reviewsensebackend.processing.entity.ProcessingError;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ProcessingErrorRepository extends JpaRepository<ProcessingError, UUID> {
    List<ProcessingError> findByJobIdOrderByOccurredAtAsc(UUID jobId);
}