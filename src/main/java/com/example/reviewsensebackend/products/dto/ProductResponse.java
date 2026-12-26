package com.example.reviewsensebackend.products.dto;

import com.example.reviewsensebackend.products.entity.Product;
import java.time.Instant;
import java.util.UUID;

public record ProductResponse(UUID id, UUID workspaceId, String name, long reviewCount, Instant createdAt) {
    public static ProductResponse from(Product product, long reviewCount) {
        return new ProductResponse(product.getId(), product.getWorkspaceId(), product.getName(),
                reviewCount, product.getCreatedAt());
    }
}
