package com.example.reviewsensebackend.processing.repository;

import com.example.reviewsensebackend.processing.entity.ProcessingJob;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface ProcessingJobRepository extends JpaRepository<ProcessingJob, UUID> {
    Page<ProcessingJob> findByTenantIdOrderByCreatedAtDesc(UUID tenantId, Pageable pageable);
    Optional<ProcessingJob> findByIdAndTenantId(UUID id, UUID tenantId);
}