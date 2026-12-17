package com.example.reviewsensebackend.reviews.entity;

import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "aspect_result")
public class AspectResult {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "analysis_id", nullable = false)
    private ReviewAnalysis analysis;

    @Column(name = "aspect", nullable = false, length = 128)
    private String aspect;

    @Enumerated(EnumType.STRING)
    @Column(name = "sentiment_label", nullable = false, length = 16)
    private SentimentLabel sentimentLabel;

    @Column(name = "confidence")
    private Double confidence;

    @Column(name = "snippet", columnDefinition = "text")
    private String snippet;

    // --- Getters and Setters ---
    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public ReviewAnalysis getAnalysis() { return analysis; }
    public void setAnalysis(ReviewAnalysis analysis) { this.analysis = analysis; }
    public String getAspect() { return aspect; }
    public void setAspect(String aspect) { this.aspect = aspect; }
    public SentimentLabel getSentimentLabel() { return sentimentLabel; }
    public void setSentimentLabel(SentimentLabel sentimentLabel) { this.sentimentLabel = sentimentLabel; }
    public Double getConfidence() { return confidence; }
    public void setConfidence(Double confidence) { this.confidence = confidence; }
    public String getSnippet() { return snippet; }
    public void setSnippet(String snippet) { this.snippet = snippet; }
}
