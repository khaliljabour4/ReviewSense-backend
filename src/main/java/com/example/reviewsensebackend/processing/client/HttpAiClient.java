package com.example.reviewsensebackend.processing.client;

import com.example.reviewsensebackend.processing.dto.AiBatchRequest;
import com.example.reviewsensebackend.processing.dto.AiBatchResponse;
import com.example.reviewsensebackend.processing.exception.AiServiceException;
import tools.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Component
@ConditionalOnProperty(name = "ai.mock", havingValue = "false", matchIfMissing = true)
public class HttpAiClient implements AiClient {
    private final RestClient restClient;

    public HttpAiClient(@Value("${ai.service.url:http://localhost:8000}") String serviceUrl) {
        this.restClient = RestClient.builder().baseUrl(serviceUrl).build();
    }

    @Override
    public AiBatchResponse analyzeBatch(AiBatchRequest request) {
        List<AiBatchResponse.AiReviewResult> results = new ArrayList<>();
        for (AiBatchRequest.AiReviewItem item : request.items()) {
            JsonNode response = predict(item.text());
            JsonNode data = unwrap(response);
            String label = readLabel(data);
            double confidence = readConfidence(data, label);
            results.add(new AiBatchResponse.AiReviewResult(
                    item.reviewId(), label, confidence, item.languageHint(), "ai-service",
                    Instant.now(), List.of()));
        }
        return new AiBatchResponse(results);
    }

    private JsonNode predict(String text) {
        try {
            return restClient.post().uri("/predict").body(Map.of("text", text))
                    .retrieve().body(JsonNode.class);
        } catch (HttpClientErrorException.NotFound notFound) {
            try {
                return restClient.post().uri("/analyze").body(Map.of("text", text))
                        .retrieve().body(JsonNode.class);
            } catch (Exception exception) {
                throw new AiServiceException("AI service does not provide /predict or /analyze", exception);
            }
        } catch (Exception exception) {
            throw new AiServiceException("AI prediction request failed", exception);
        }
    }

    private JsonNode unwrap(JsonNode response) {
        if (response == null || response.isNull()) {
            throw new AiServiceException("AI service returned an empty response");
        }
        JsonNode node = response.isArray() && !response.isEmpty() ? response.get(0) : response;
        for (String nested : List.of("prediction", "result", "data")) {
            if (node.has(nested) && node.get(nested).isObject()) {
                return node.get(nested);
            }
        }
        return node;
    }

    private String readLabel(JsonNode node) {
        for (String field : List.of("sentiment", "label", "class")) {
            JsonNode value = node.get(field);
            if (value != null && value.isValueNode()) {
                String normalized = normalizeLabel(value.asText());
                if (normalized != null) return normalized;
            }
        }
        JsonNode scores = node.get("scores");
        if (scores != null && scores.isObject()) {
            String winner = null;
            double high = Double.NEGATIVE_INFINITY;
            for (Map.Entry<String, JsonNode> entry : scores.properties()) {
                if (entry.getValue().isNumber() && entry.getValue().asDouble() > high) {
                    high = entry.getValue().asDouble();
                    winner = entry.getKey();
                }
            }
            String normalized = normalizeLabel(winner);
            if (normalized != null) return normalized;
        }
        throw new AiServiceException("AI response did not contain a sentiment label or scores");
    }

    private double readConfidence(JsonNode node, String label) {
        for (String field : List.of("confidence", "score")) {
            JsonNode value = node.get(field);
            if (value != null && value.isNumber()) return clamp(value.asDouble());
        }
        JsonNode scores = node.get("scores");
        if (scores != null && scores.isObject()) {
            for (String key : List.of(label.toLowerCase(Locale.ROOT), label)) {
                JsonNode score = scores.get(key);
                if (score != null && score.isNumber()) return clamp(score.asDouble());
            }
        }
        return 0d;
    }

    private String normalizeLabel(String raw) {
        if (raw == null) return null;
        String label = raw.toLowerCase(Locale.ROOT);
        if (label.contains("positive")) return "POSITIVE";
        if (label.contains("negative")) return "NEGATIVE";
        if (label.contains("neutral")) return "NEUTRAL";
        if (label.contains("mixed")) return "MIXED";
        return null;
    }

    private double clamp(double value) {
        return Math.max(0d, Math.min(1d, value));
    }
}
