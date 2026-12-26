package com.example.reviewsensebackend.workspaces.repository;

import com.example.reviewsensebackend.workspaces.entity.Workspace;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {
    List<Workspace> findByOwnerEmailIgnoreCaseOrderByCreatedAtDesc(String email);
    Optional<Workspace> findByIdAndOwnerEmailIgnoreCase(UUID id, String email);

    @Query("select w.id from Workspace w where w.owner.id = :ownerId")
    List<UUID> findWorkspaceIdsByOwnerId(@Param("ownerId") UUID ownerId);
}
