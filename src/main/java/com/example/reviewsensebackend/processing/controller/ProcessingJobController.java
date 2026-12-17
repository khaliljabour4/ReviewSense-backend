package com.example.reviewsensebackend.processing.controller;

import com.example.reviewsensebackend.processing.dto.JobResponseDto;
import com.example.reviewsensebackend.processing.entity.ProcessingError;
import com.example.reviewsensebackend.processing.service.ProcessingService;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/jobs")
public class ProcessingJobController {

    private final ProcessingService processingService;

    public ProcessingJobController(ProcessingService processingService) {
        this.processingService = processingService;
    }

    @GetMapping
    public ResponseEntity<Page<JobResponseDto>> listJobs(Pageable pageable) {
        return ResponseEntity.ok(processingService.listJobs(getTenantId(), pageable));
    }

    @GetMapping("/{jobId}")
    public ResponseEntity<JobResponseDto> getJob(@PathVariable UUID jobId) {
        return ResponseEntity.ok(processingService.getJob(jobId, getTenantId()));
    }

    @PostMapping("/{jobId}/cancel")
    public ResponseEntity<Void> cancelJob(@PathVariable UUID jobId) {
        processingService.cancelJob(jobId, getTenantId());
        return ResponseEntity.ok().build();
    }

    @GetMapping("/{jobId}/errors")
    public ResponseEntity<List<ProcessingError>> getJobErrors(@PathVariable UUID jobId) {
        return ResponseEntity.ok(processingService.getJobErrors(jobId, getTenantId()));
    }

    private UUID getTenantId() {
        // PLACEHOLDER: Khalil will provide this in his security module
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}