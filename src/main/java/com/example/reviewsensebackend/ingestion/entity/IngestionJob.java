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
@Table(name = "ingestion_job",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_ingestion_job_uploaded_file", columnNames = {"uploaded_file_id"})
        },
        indexes = {
                @Index(name = "idx_ingestion_job_tenant_source", columnList = "tenant_id, source_id"),
                @Index(name = "idx_ingestion_job_tenant_status", columnList = "tenant_id, status"),
                @Index(name = "idx_ingestion_job_tenant_created", columnList = "tenant_id, created_at")
        })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class IngestionJob {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "uploaded_file_id", unique = true)
    private UUID uploadedFileId;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private IngestionStatus status;

    @Column(name = "received_count", nullable = false)
    private int receivedCount;

    @Column(name = "accepted_count", nullable = false)
    private int acceptedCount;

    @Column(name = "rejected_count", nullable = false)
    private int rejectedCount;

    @Column(name = "duplicate_count", nullable = false)
    private int duplicateCount;

    @Column(name = "error_code", length = 64)
    private String errorCode;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public IngestionJob(UUID tenantId, UUID sourceId, UUID uploadedFileId) {
        this.tenantId = tenantId;
        this.sourceId = sourceId;
        this.uploadedFileId = uploadedFileId;
        this.status = IngestionStatus.PENDING;
    }

    public void resetForRetry() {
        this.status = IngestionStatus.PENDING;
        this.receivedCount = 0;
        this.acceptedCount = 0;
        this.rejectedCount = 0;
        this.duplicateCount = 0;
        this.errorCode = null;
        this.errorMessage = null;
        this.startedAt = null;
        this.completedAt = null;
    }

    public boolean isTerminal() {
        return status == IngestionStatus.COMPLETED
                || status == IngestionStatus.PARTIALLY_COMPLETED
                || status == IngestionStatus.FAILED;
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
