package com.example.reviewsensebackend.ingestion.repository;

import com.example.reviewsensebackend.ingestion.entity.DataSource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface DataSourceRepository extends JpaRepository<DataSource, UUID> {

    Optional<DataSource> findByIdAndTenantId(UUID id, UUID tenantId);

    Page<DataSource> findByTenantId(UUID tenantId, Pageable pageable);

    boolean existsByTenantIdAndName(UUID tenantId, String name);
}
