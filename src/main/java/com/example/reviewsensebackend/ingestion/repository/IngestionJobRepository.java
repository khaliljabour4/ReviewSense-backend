package com.example.reviewsensebackend.ingestion.repository;

import com.example.reviewsensebackend.ingestion.entity.IngestionJob;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface IngestionJobRepository extends JpaRepository<IngestionJob, UUID> {

    Optional<IngestionJob> findByIdAndTenantId(UUID id, UUID tenantId);

    Optional<IngestionJob> findByTenantIdAndUploadedFileId(UUID tenantId, UUID uploadedFileId);
}
