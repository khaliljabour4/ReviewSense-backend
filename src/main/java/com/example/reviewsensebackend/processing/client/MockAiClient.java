package com.example.reviewsensebackend.processing.client;

import com.example.reviewsensebackend.processing.dto.AiBatchRequest;
import com.example.reviewsensebackend.processing.dto.AiBatchResponse;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Component
public class MockAiClient implements AiClient {
    @Override
    public AiBatchResponse analyzeBatch(AiBatchRequest request) {
        // Mocking a quick response
        List<AiBatchResponse.AiReviewResult> results = request.items().stream()
                .map(item -> new AiBatchResponse.AiReviewResult(
                        item.reviewId(), "POSITIVE", 0.95, "en", "mock-v1", Instant.now(),
                        List.of(new AiBatchResponse.AiAspectResult("service", "POSITIVE", 0.9, "Great!"))
                )).collect(Collectors.toList());
        return new AiBatchResponse(results);
    }
}