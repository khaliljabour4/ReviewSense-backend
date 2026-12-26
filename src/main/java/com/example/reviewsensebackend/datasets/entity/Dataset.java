package com.example.reviewsensebackend.datasets.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "datasets")
public class Dataset {
    @Id
    private UUID id;

    @Column(name = "workspace_id", nullable = false)
    private UUID workspaceId;

    @Column(nullable = false, length = 160)
    private String name;

    @Column(name = "file_name", nullable = false, length = 255)
    private String fileName;

    @Column(name = "raw_csv", columnDefinition = "text")
    private String rawCsv;

    @Column(name = "object_key", length = 1024)
    private String objectKey;

    @Column(name = "headers_json", nullable = false, columnDefinition = "text")
    private String headersJson;

    @Column(name = "mapping_json", nullable = false, columnDefinition = "text")
    private String mappingJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 24)
    private DatasetStatus status;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "processed_rows", nullable = false)
    private int processedRows;

    @Column(name = "accepted_reviews", nullable = false)
    private int acceptedReviews;

    @Column(name = "rejected_rows", nullable = false)
    private int rejectedRows;

    @Column(length = 1000)
    private String error;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Dataset() {}

    public Dataset(UUID id, UUID workspaceId, String name, String fileName, String objectKey,
                   String headersJson, String mappingJson, DatasetStatus status, int rowCount) {
        this.id = id;
        this.workspaceId = workspaceId;
        this.name = name;
        this.fileName = fileName;
        this.objectKey = objectKey;
        this.headersJson = headersJson;
        this.mappingJson = mappingJson;
        this.status = status;
        this.rowCount = rowCount;
    }

    @PrePersist
    void onCreate() { createdAt = updatedAt = Instant.now(); }

    @PreUpdate
    void onUpdate() { updatedAt = Instant.now(); }

    public UUID getId() { return id; }
    public UUID getWorkspaceId() { return workspaceId; }
    public String getName() { return name; }
    public String getFileName() { return fileName; }
    public String getRawCsv() { return rawCsv; }
    public String getObjectKey() { return objectKey; }
    public String getHeadersJson() { return headersJson; }
    public String getMappingJson() { return mappingJson; }
    public void setMappingJson(String mappingJson) { this.mappingJson = mappingJson; }
    public DatasetStatus getStatus() { return status; }
    public void setStatus(DatasetStatus status) { this.status = status; }
    public int getRowCount() { return rowCount; }
    public int getProcessedRows() { return processedRows; }
    public void setProcessedRows(int processedRows) { this.processedRows = processedRows; }
    public int getAcceptedReviews() { return acceptedReviews; }
    public void setAcceptedReviews(int acceptedReviews) { this.acceptedReviews = acceptedReviews; }
    public int getRejectedRows() { return rejectedRows; }
    public void setRejectedRows(int rejectedRows) { this.rejectedRows = rejectedRows; }
    public String getError() { return error; }
    public void setError(String error) { this.error = error; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
