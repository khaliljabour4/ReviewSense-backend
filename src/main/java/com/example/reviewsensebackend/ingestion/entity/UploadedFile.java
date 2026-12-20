package com.example.reviewsensebackend.ingestion.entity;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "uploaded_file",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_uploaded_file_object_key", columnNames = {"object_key"}),
                @UniqueConstraint(name = "uk_uploaded_file_tenant_source_checksum", columnNames = {"tenant_id", "source_id", "checksum"})
        },
        indexes = {
                @Index(name = "idx_uploaded_file_tenant_source", columnList = "tenant_id, source_id"),
                @Index(name = "idx_uploaded_file_tenant_created", columnList = "tenant_id, created_at")
        })
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PUBLIC)
public class UploadedFile {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "source_id", nullable = false)
    private UUID sourceId;

    @Column(name = "original_filename", nullable = false, length = 255)
    private String originalFilename;

    @Column(name = "object_key", nullable = false, length = 1024)
    private String objectKey;

    @Column(name = "mime_type", nullable = false, length = 127)
    private String mimeType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "checksum", nullable = false, length = 64)
    private String checksum;

    @Column(name = "encoding", nullable = false, length = 32)
    private String encoding;

    @Column(name = "delimiter", length = 4)
    private String delimiter;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "detected_columns", nullable = false)
    private List<DetectedColumn> detectedColumns = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "sample_rows", nullable = false)
    private List<List<String>> sampleRows = new ArrayList<>();

    @Column(name = "data_row_count", nullable = false)
    private int dataRowCount;

    @Column(name = "uploaded_by")
    private UUID uploadedBy;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (uploadedAt == null) {
            uploadedAt = now;
        }
        if (createdAt == null) {
            createdAt = now;
        }
        updatedAt = now;
        if (detectedColumns == null) {
            detectedColumns = new ArrayList<>();
        }
        if (sampleRows == null) {
            sampleRows = new ArrayList<>();
        }
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }
}
