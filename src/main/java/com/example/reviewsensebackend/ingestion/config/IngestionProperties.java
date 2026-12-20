package com.example.reviewsensebackend.ingestion.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import java.util.ArrayList;
import java.util.List;

@Component
@ConfigurationProperties(prefix = "reviewsense.ingestion")
@Getter
@Setter
public class IngestionProperties {

    private DataSize maxFileSize = DataSize.ofMegabytes(10);
    private int sampleRows = 20;
    private int maxReviewTextLength = 10_000;
    private int ratingMin = 1;
    private int ratingMax = 5;
    private int importBatchSize = 500;
    private List<String> allowedExtensions = new ArrayList<>(List.of("csv"));

    public long maxFileSizeBytes() {
        return maxFileSize.toBytes();
    }
}
