package com.example.reviewsensebackend.ingestion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "column_mapping",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_column_mapping_file_column", columnNames = {"uploaded_file_id", "source_column"}),
                @UniqueConstraint(name = "uk_column_mapping_file_target", columnNames = {"uploaded_file_id", "target_field"})
        },
        indexes = {
                @Index(name = "idx_column_mapping_tenant_file", columnList = "tenant_id, uploaded_file_id")
        })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ColumnMapping {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "uploaded_file_id", nullable = false)
    private UUID uploadedFileId;

    @Column(name = "source_column", nullable = false, length = 255)
    private String sourceColumn;

    @Enumerated(EnumType.STRING)
    @Column(name = "target_field", nullable = false, length = 32)
    private TargetField targetField;

    @Column(name = "required", nullable = false)
    private boolean required;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public ColumnMapping(UUID tenantId, UUID uploadedFileId, String sourceColumn, TargetField targetField) {
        this.tenantId = tenantId;
        this.uploadedFileId = uploadedFileId;
        this.sourceColumn = sourceColumn;
        this.targetField = targetField;
        this.required = targetField == TargetField.REVIEW_TEXT;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
