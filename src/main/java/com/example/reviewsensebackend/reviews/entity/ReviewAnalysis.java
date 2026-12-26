package com.example.reviewsensebackend.reviews.entity;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "analysis_results",
        uniqueConstraints = @UniqueConstraint(name = "uk_review_analysis_review", columnNames = "review_id")
)
public class ReviewAnalysis {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "review_id", nullable = false)
    private UUID reviewId;

    @Enumerated(EnumType.STRING)
    @Column(name = "sentiment_label", nullable = false, length = 16)
    private SentimentLabel sentimentLabel;

    @Column(name = "confidence", nullable = false)
    private Double confidence;

    @Column(name = "language", length = 16)
    private String language;

    @Column(name = "model_version", nullable = false, length = 64)
    private String modelVersion;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;

    @OneToMany(mappedBy = "analysis", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<AspectResult> aspects = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() { this.createdAt = Instant.now(); }

    // --- Getters and Setters ---
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getReviewId() { return reviewId; }
    public void setReviewId(UUID reviewId) { this.reviewId = reviewId; }
    public SentimentLabel getSentimentLabel() { return sentimentLabel; }
    public void setSentimentLabel(SentimentLabel sentimentLabel) { this.sentimentLabel = sentimentLabel; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getLanguage() { return language; }
    public void setLanguage(String language) { this.language = language; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    public Instant getProcessedAt() { return processedAt; }
    public void setProcessedAt(Instant processedAt) { this.processedAt = processedAt; }
    public List<AspectResult> getAspects() { return aspects; }
    public void setAspects(List<AspectResult> aspects) { this.aspects = aspects; }
    public Instant getCreatedAt() { return createdAt; }
}
