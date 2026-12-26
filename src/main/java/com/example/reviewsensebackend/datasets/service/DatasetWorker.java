package com.example.reviewsensebackend.datasets.service;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class DatasetWorker {
    private static final Logger log = LoggerFactory.getLogger(DatasetWorker.class);
    private final DatasetProcessingService processingService;

    @Async
    public void processAsync(UUID datasetId) {
        try {
            processingService.process(datasetId);
        } catch (RuntimeException exception) {
            log.error("Dataset processing transaction failed for {}", datasetId, exception);
            String detail = exception.getMessage() == null
                    ? exception.getClass().getSimpleName()
                    : exception.getMessage();
            processingService.markFailed(
                    datasetId,
                    "Dataset processing failed: " + detail);
        }
    }
}
