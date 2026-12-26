package com.example.reviewsensebackend.products.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "products", uniqueConstraints = @UniqueConstraint(
        name = "uk_product_workspace_name", columnNames = {"workspace_id", "normalized_name"}))
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "normalized_name", nullable = false, length = 200)
    private String normalizedName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Product() {}

    public Product(UUID workspaceId, String name) {
        this.workspaceId = workspaceId;
        this.name = name.trim();
        this.normalizedName = name.trim().toLowerCase(java.util.Locale.ROOT);
    }

    @PrePersist
    void onCreate() { createdAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getWorkspaceId() { return workspaceId; }
    public String getName() { return name; }
    public Instant getCreatedAt() { return createdAt; }
}
