package com.example.reviewsensebackend.ingestion.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "rejected_row",
        indexes = {
                @Index(name = "idx_rejected_row_tenant_job", columnList = "tenant_id, ingestion_job_id"),
                @Index(name = "idx_rejected_row_job_row", columnList = "ingestion_job_id, row_number")
        })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RejectedRow {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "ingestion_job_id", nullable = false)
    private UUID ingestionJobId;

    @Column(name = "row_number", nullable = false)
    private int rowNumber;

    @Column(name = "reason_code", nullable = false, length = 48)
    private String reasonCode;

    @Column(name = "reason_message", nullable = false, length = 500)
    private String reasonMessage;

    @Column(name = "raw_row", columnDefinition = "text")
    private String rawRow;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public RejectedRow(UUID tenantId, UUID ingestionJobId, int rowNumber, String reasonCode, String reasonMessage, String rawRow) {
        this.tenantId = tenantId;
        this.ingestionJobId = ingestionJobId;
        this.rowNumber = rowNumber;
        this.reasonCode = reasonCode;
        this.reasonMessage = reasonMessage;
        this.rawRow = rawRow;
    }

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }
}
