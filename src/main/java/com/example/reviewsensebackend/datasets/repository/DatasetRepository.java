package com.example.reviewsensebackend.datasets.repository;

import com.example.reviewsensebackend.datasets.entity.Dataset;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatasetRepository extends JpaRepository<Dataset, UUID> {
    List<Dataset> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);
    Optional<Dataset> findByIdAndWorkspaceId(UUID id, UUID workspaceId);
    long countByWorkspaceIdIn(Iterable<UUID> workspaceIds);
}
