package com.example.reviewsensebackend.ingestion.controller;

import com.example.reviewsensebackend.ingestion.dto.response.IngestionJobResponse;
import com.example.reviewsensebackend.ingestion.dto.response.PageResponse;
import com.example.reviewsensebackend.ingestion.dto.response.RejectedRowResponse;
import com.example.reviewsensebackend.ingestion.service.IngestionJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ingestion-jobs")
@RequiredArgsConstructor
public class IngestionJobController {

    private final IngestionJobService ingestionJobService;

    @GetMapping("/{jobId}")
    public IngestionJobResponse getJob(@PathVariable UUID jobId) {
        return ingestionJobService.getJob(jobId);
    }

    @GetMapping("/{jobId}/rejections")
    public PageResponse<RejectedRowResponse> getRejections(
            @PathVariable UUID jobId,
            @RequestParam(required = false) String reasonCode,
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return ingestionJobService.getRejections(jobId, reasonCode, page, size);
    }
}
