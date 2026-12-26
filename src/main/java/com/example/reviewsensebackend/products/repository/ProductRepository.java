package com.example.reviewsensebackend.products.repository;

import com.example.reviewsensebackend.products.entity.Product;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ProductRepository extends JpaRepository<Product, UUID> {
    List<Product> findByWorkspaceIdOrderByNameAsc(UUID workspaceId);
    Optional<Product> findByWorkspaceIdAndNormalizedName(UUID workspaceId, String normalizedName);
}
