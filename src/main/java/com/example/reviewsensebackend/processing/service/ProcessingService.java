package com.example.reviewsensebackend.processing.service;

import com.example.reviewsensebackend.processing.client.AiClient;
import com.example.reviewsensebackend.processing.dto.AiBatchRequest;
import com.example.reviewsensebackend.processing.dto.AiBatchResponse;
import com.example.reviewsensebackend.processing.dto.JobResponseDto;
import com.example.reviewsensebackend.processing.entity.*;
import com.example.reviewsensebackend.processing.exception.AiServiceException;
import com.example.reviewsensebackend.processing.repository.ProcessingErrorRepository;
import com.example.reviewsensebackend.processing.repository.ProcessingJobRepository;
import com.example.reviewsensebackend.processing.repository.ProcessingJobReviewRepository;
import com.example.reviewsensebackend.reviews.entity.AspectResult;
import com.example.reviewsensebackend.reviews.entity.Review;
import com.example.reviewsensebackend.reviews.entity.ReviewAnalysis;
import com.example.reviewsensebackend.reviews.entity.SentimentLabel;
import com.example.reviewsensebackend.reviews.repository.ReviewAnalysisRepository;
import com.example.reviewsensebackend.reviews.repository.ReviewRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ProcessingService {

    private final ProcessingJobRepository jobRepository;
    private final ProcessingJobReviewRepository jobReviewRepository;
    private final ProcessingErrorRepository errorRepository;
    private final ReviewRepository reviewRepository;
    private final ReviewAnalysisRepository analysisRepository;
    private final AiClient aiClient;

    public ProcessingService(
            ProcessingJobRepository jobRepository, ProcessingJobReviewRepository jobReviewRepository,
            ProcessingErrorRepository errorRepository, ReviewRepository reviewRepository,
            ReviewAnalysisRepository analysisRepository, AiClient aiClient) {
        this.jobRepository = jobRepository;
        this.jobReviewRepository = jobReviewRepository;
        this.errorRepository = errorRepository;
        this.reviewRepository = reviewRepository;
        this.analysisRepository = analysisRepository;
        this.aiClient = aiClient;
    }

    @Transactional
    public UUID startProcessingJob(UUID tenantId, String jobType, List<UUID> reviewIds) {
        ProcessingJob job = new ProcessingJob();
        job.setTenantId(tenantId);
        job.setJobType(jobType);
        job.setStatus(ProcessingStatus.PENDING);
        job.setTotalItems(reviewIds.size());
        jobRepository.save(job);

        List<ProcessingJobReview> links = reviewIds.stream().map(rid -> {
            ProcessingJobReview link = new ProcessingJobReview();
            link.setJobId(job.getId());
            link.setReviewId(rid);
            link.setStatus(ProcessingStatus.PENDING);
            return link;
        }).collect(Collectors.toList());
        jobReviewRepository.saveAll(links);

        executeJob(job, reviewIds);
        return job.getId();
    }

    private void executeJob(ProcessingJob job, List<UUID> reviewIds) {
        job.setStatus(ProcessingStatus.RUNNING);
        job.setStartedAt(Instant.now());
        jobRepository.save(job);

        List<Review> reviews = reviewRepository.findAllById(reviewIds);
        int batchSize = 50;

        for (int i = 0; i < reviews.size(); i += batchSize) {
            List<Review> chunk = reviews.subList(i, Math.min(i + batchSize, reviews.size()));
            AiBatchRequest request = new AiBatchRequest(chunk.stream()
                    .map(r -> new AiBatchRequest.AiReviewItem(r.getId().toString(), r.getReviewText(), r.getLanguage()))
                    .collect(Collectors.toList()));

            try {
                AiBatchResponse response = aiClient.analyzeBatch(request);
                persistResults(response, job);
                job.setProcessedItems(job.getProcessedItems() + chunk.size());
            } catch (AiServiceException e) {
                job.setFailedItems(job.getFailedItems() + chunk.size());
                job.setRetryable(true);
                job.setErrorSummary(e.getMessage());
                saveJobError(job.getId(), null, ProcessingErrorReason.AI_UNAVAILABLE, e.getMessage());
            }
            jobRepository.save(job);
        }

        job.setStatus(job.getFailedItems() == job.getTotalItems() ? ProcessingStatus.FAILED : ProcessingStatus.COMPLETED);
        job.setCompletedAt(Instant.now());
        jobRepository.save(job);
    }

    private void persistResults(AiBatchResponse response, ProcessingJob job) {
        for (AiBatchResponse.AiReviewResult result : response.results()) {
            UUID reviewId = UUID.fromString(result.reviewId());
            ReviewAnalysis analysis = new ReviewAnalysis();
            analysis.setReviewId(reviewId);
            analysis.setSentimentLabel(SentimentLabel.valueOf(result.sentimentLabel()));
            analysis.setConfidence(result.confidence());
            analysis.setLanguage(result.language());
            analysis.setModelVersion(result.modelVersion());
            analysis.setProcessedAt(result.processedAt());

            if (result.aspects() != null) {
                analysis.setAspects(result.aspects().stream().map(a -> {
                    AspectResult ar = new AspectResult();
                    ar.setAnalysis(analysis);
                    ar.setAspect(a.aspect());
                    ar.setSentimentLabel(SentimentLabel.valueOf(a.sentimentLabel()));
                    ar.setConfidence(a.confidence());
                    ar.setSnippet(a.snippet());
                    return ar;
                }).collect(Collectors.toList()));
            }
            analysisRepository.save(analysis);

            jobReviewRepository.findByJobId(job.getId()).stream()
                    .filter(jr -> jr.getReviewId().equals(reviewId)).findFirst()
                    .ifPresent(jr -> {
                        jr.setStatus(ProcessingStatus.COMPLETED);
                        jr.setProcessedAt(Instant.now());
                        jobReviewRepository.save(jr);
                    });
        }
    }

    private void saveJobError(UUID jobId, UUID reviewId, ProcessingErrorReason reason, String msg) {
        ProcessingError err = new ProcessingError();
        err.setJobId(jobId);
        err.setReviewId(reviewId);
        err.setReasonCode(reason);
        err.setMessage(msg);
        errorRepository.save(err);
    }

    @Transactional
    public void cancelJob(UUID jobId, UUID tenantId) {
        jobRepository.findByIdAndTenantId(jobId, tenantId).ifPresent(job -> {
            if (job.getStatus() == ProcessingStatus.PENDING || job.getStatus() == ProcessingStatus.RUNNING) {
                job.setStatus(ProcessingStatus.CANCELLED);
                job.setCancelledAt(Instant.now());
                jobRepository.save(job);
            }
        });
    }

    @Transactional(readOnly = true)
    public Page<JobResponseDto> listJobs(UUID tenantId, Pageable pageable) {
        return jobRepository.findByTenantIdOrderByCreatedAtDesc(tenantId, pageable).map(this::mapJob);
    }

    @Transactional(readOnly = true)
    public JobResponseDto getJob(UUID jobId, UUID tenantId) {
        return jobRepository.findByIdAndTenantId(jobId, tenantId)
                .map(this::mapJob).orElseThrow(() -> new RuntimeException("Job not found"));
    }

    @Transactional(readOnly = true)
    public List<ProcessingError> getJobErrors(UUID jobId, UUID tenantId) {
        if (jobRepository.findByIdAndTenantId(jobId, tenantId).isEmpty()) {
            throw new RuntimeException("Job not found");
        }
        return errorRepository.findByJobIdOrderByOccurredAtAsc(jobId);
    }

    private JobResponseDto mapJob(ProcessingJob job) {
        return new JobResponseDto(
                job.getId(), job.getJobType(), job.getStatus().name(), job.getTotalItems(),
                job.getProcessedItems(), job.getFailedItems(), job.isRetryable(),
                job.getErrorSummary(), job.getCreatedAt(), job.getStartedAt(), job.getCompletedAt()
        );
    }
}