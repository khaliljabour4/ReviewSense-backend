package com.example.reviewsensebackend.processing.client;

import com.example.reviewsensebackend.processing.dto.AiBatchRequest;
import com.example.reviewsensebackend.processing.dto.AiBatchResponse;

public interface AiClient {
    AiBatchResponse analyzeBatch(AiBatchRequest request);
}