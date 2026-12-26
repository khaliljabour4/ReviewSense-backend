package com.example.reviewsensebackend.datasets.service;

import com.example.reviewsensebackend.datasets.entity.Dataset;
import com.example.reviewsensebackend.datasets.entity.DatasetStatus;
import com.example.reviewsensebackend.datasets.repository.DatasetRepository;
import com.example.reviewsensebackend.ingestion.storage.CsvObjectStorage;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvReviewParser;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvSummary;
import com.example.reviewsensebackend.processing.client.AiClient;
import com.example.reviewsensebackend.processing.dto.AiBatchRequest;
import com.example.reviewsensebackend.processing.dto.AiBatchResponse;
import com.example.reviewsensebackend.processing.exception.AiServiceException;
import com.example.reviewsensebackend.products.entity.Product;
import com.example.reviewsensebackend.products.repository.ProductRepository;
import com.example.reviewsensebackend.reviews.entity.AspectResult;
import com.example.reviewsensebackend.reviews.entity.Review;
import com.example.reviewsensebackend.reviews.entity.ReviewAnalysis;
import com.example.reviewsensebackend.reviews.entity.SentimentLabel;
import com.example.reviewsensebackend.reviews.repository.ReviewAnalysisRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DatasetProcessingService {
    private final DatasetRepository datasetRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewAnalysisRepository analysisRepository;
    private final ProductRepository productRepository;
    private final CsvReviewParser csvParser;
    private final CsvObjectStorage objectStorage;
    private final AiClient aiClient;
    private final ObjectMapper objectMapper;

    @Transactional
    public void process(UUID datasetId) {
        Dataset dataset = datasetRepository.findById(datasetId).orElse(null);
        if (dataset == null) return;
        dataset.setStatus(DatasetStatus.PROCESSING);
        try {
            Map<String, String> mapping = objectMapper.readValue(
                    dataset.getMappingJson(), new TypeReference<>() {});
            Map<String, String> targetToSource = new HashMap<>();
            mapping.forEach((source, target) -> targetToSource.put(target, source));
            List<Review> reviewBatch = new ArrayList<>(50);
            Set<String> seenExternalIds = new HashSet<>();
            Set<String> seenContentHashes = new HashSet<>();
            int[] rejected = {0};
            int[] accepted = {0};
            CsvSummary parsed;
            if (dataset.getObjectKey() != null) {
                try (InputStream input = objectStorage.getObject(dataset.getObjectKey());
                     InputStreamReader reader = new InputStreamReader(input, StandardCharsets.UTF_8)) {
                    parsed = csvParser.parse(reader, row -> {
                        Review review = parseReview(
                                row, targetToSource, dataset, seenExternalIds, seenContentHashes);
                        if (review == null) {
                            if (value(row, targetToSource, "reviewText").isBlank()) rejected[0]++;
                            return;
                        }
                        reviewBatch.add(review);
                        accepted[0]++;
                        if (reviewBatch.size() == 50) {
                            analyzeBatch(reviewBatch);
                            reviewBatch.clear();
                        }
                    });
                }
            } else if (dataset.getRawCsv() != null) {
                parsed = csvParser.parse(new StringReader(dataset.getRawCsv()), row -> {
                    Review review = parseReview(
                            row, targetToSource, dataset, seenExternalIds, seenContentHashes);
                    if (review == null) {
                        if (value(row, targetToSource, "reviewText").isBlank()) rejected[0]++;
                        return;
                    }
                    reviewBatch.add(review);
                    accepted[0]++;
                    if (reviewBatch.size() == 50) {
                        analyzeBatch(reviewBatch);
                        reviewBatch.clear();
                    }
                });
            } else {
                throw new IllegalStateException("Dataset has no stored CSV object");
            }
            if (!reviewBatch.isEmpty()) analyzeBatch(reviewBatch);
            dataset.setProcessedRows(Math.toIntExact(parsed.rowCount()));
            dataset.setAcceptedReviews(accepted[0]);
            dataset.setRejectedRows(rejected[0]);
            dataset.setStatus(DatasetStatus.COMPLETED);
        } catch (Exception exception) {
            dataset.setStatus(DatasetStatus.FAILED);
            dataset.setError(exception instanceof AiServiceException
                    ? exception.getMessage() : "Dataset processing failed: " + exception.getMessage());
        }
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void markFailed(UUID datasetId, String message) {
        datasetRepository.findById(datasetId).ifPresent(dataset -> {
            dataset.setStatus(DatasetStatus.FAILED);
            dataset.setError(message);
        });
    }

    private Review parseReview(
            Map<String, String> row,
            Map<String, String> mapping,
            Dataset dataset,
            Set<String> seenExternalIds,
            Set<String> seenContentHashes
    ) {
        String text = value(row, mapping, "reviewText");
        if (text.isBlank()) return null;

        String productName = value(row, mapping, "productName");
        if (!productName.isBlank()) {
            String normalized = productName.toLowerCase(Locale.ROOT);
            if (productRepository.findByWorkspaceIdAndNormalizedName(dataset.getWorkspaceId(), normalized).isEmpty()) {
                productRepository.save(new Product(dataset.getWorkspaceId(), productName));
            }
        }
        OffsetDateTime date = parseDate(value(row, mapping, "reviewDate"));
        String externalId = emptyToNull(value(row, mapping, "externalId"));
        String hash = contentHash(text, date, dataset.getId(), externalId);
        boolean duplicate;
        if (externalId != null) {
            duplicate = !seenExternalIds.add(externalId)
                    || reviewRepository.existsByTenantIdAndSourceIdAndExternalId(
                            dataset.getWorkspaceId(), dataset.getId(), externalId);
        } else {
            duplicate = !seenContentHashes.add(hash)
                    || reviewRepository.existsByTenantIdAndSourceIdAndContentHash(
                            dataset.getWorkspaceId(), dataset.getId(), hash);
        }
        if (duplicate) return null;

        Review review = new Review();
        review.setTenantId(dataset.getWorkspaceId());
        review.setSourceId(dataset.getId());
        review.setExternalId(externalId);
        review.setContentHash(hash);
        review.setReviewText(text);
        review.setProductName(emptyToNull(productName));
        review.setRating(parseRating(value(row, mapping, "rating")));
        review.setReviewDate(date);
        review.setLanguage(emptyToNull(value(row, mapping, "language")));
        return reviewRepository.save(review);
    }

    private void analyzeBatch(List<Review> reviews) {
        AiBatchResponse response = aiClient.analyzeBatch(new AiBatchRequest(reviews.stream()
                .map(review -> new AiBatchRequest.AiReviewItem(
                        review.getId().toString(), review.getReviewText(), review.getLanguage()))
                .toList()));
        persistAnalysis(response);
    }

    private void persistAnalysis(AiBatchResponse response) {
        for (AiBatchResponse.AiReviewResult result : response.results()) {
            UUID reviewId = UUID.fromString(result.reviewId());
            if (analysisRepository.findByReviewId(reviewId).isPresent()) continue;
            ReviewAnalysis analysis = new ReviewAnalysis();
            analysis.setReviewId(reviewId);
            analysis.setSentimentLabel(SentimentLabel.valueOf(result.sentimentLabel().toUpperCase(Locale.ROOT)));
            analysis.setConfidence(result.confidence() == null ? 0d : result.confidence());
            analysis.setLanguage(result.language());
            analysis.setModelVersion(result.modelVersion() == null ? "unknown" : result.modelVersion());
            analysis.setProcessedAt(result.processedAt() == null ? Instant.now() : result.processedAt());
            if (result.aspects() != null) {
                analysis.setAspects(result.aspects().stream().map(item -> {
                    AspectResult aspect = new AspectResult();
                    aspect.setAnalysis(analysis);
                    aspect.setAspect(item.aspect());
                    aspect.setSentimentLabel(SentimentLabel.valueOf(item.sentimentLabel().toUpperCase(Locale.ROOT)));
                    aspect.setConfidence(item.confidence());
                    aspect.setSnippet(item.snippet());
                    return aspect;
                }).toList());
            }
            analysisRepository.save(analysis);
        }
    }

    private String value(Map<String, String> row, Map<String, String> mapping, String field) {
        String source = mapping.get(field);
        return source == null ? "" : Optional.ofNullable(row.get(source)).orElse("").trim();
    }

    private String emptyToNull(String value) { return value == null || value.isBlank() ? null : value; }

    private Integer parseRating(String rating) {
        if (rating == null || rating.isBlank()) return null;
        try { return Integer.valueOf(rating.trim()); } catch (NumberFormatException ignored) { return null; }
    }

    private OffsetDateTime parseDate(String value) {
        if (value == null || value.isBlank()) return null;
        try { return OffsetDateTime.parse(value); } catch (Exception ignored) {}
        try { return LocalDate.parse(value).atStartOfDay().atOffset(ZoneOffset.UTC); } catch (Exception ignored) {}
        return null;
    }

    private String contentHash(String text, OffsetDateTime date, UUID datasetId, String externalId) {
        try {
            String source = externalId == null
                    ? text.trim().toLowerCase(Locale.ROOT) + "|" + date
                    : "external|" + externalId;
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    (source + "|" + datasetId).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception exception) {
            throw new IllegalStateException("Could not fingerprint review", exception);
        }
    }
}
