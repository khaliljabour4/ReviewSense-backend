package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.exception.ApiFieldError;
import com.example.reviewsensebackend.ingestion.config.IngestionProperties;
import com.example.reviewsensebackend.ingestion.dto.response.IngestionJobResponse;
import com.example.reviewsensebackend.ingestion.dto.response.PageResponse;
import com.example.reviewsensebackend.ingestion.dto.response.RejectedRowResponse;
import com.example.reviewsensebackend.ingestion.entity.ColumnMapping;
import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;
import com.example.reviewsensebackend.ingestion.entity.IngestionJob;
import com.example.reviewsensebackend.ingestion.entity.IngestionStatus;
import com.example.reviewsensebackend.ingestion.entity.RejectedRow;
import com.example.reviewsensebackend.ingestion.entity.TargetField;
import com.example.reviewsensebackend.ingestion.entity.UploadedFile;
import com.example.reviewsensebackend.ingestion.exception.IngestionFileException;
import com.example.reviewsensebackend.ingestion.mapper.IngestionMapper;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvParseResult;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvParser;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvRow;
import com.example.reviewsensebackend.ingestion.repository.ColumnMappingRepository;
import com.example.reviewsensebackend.ingestion.repository.IngestionJobRepository;
import com.example.reviewsensebackend.ingestion.repository.RejectedRowRepository;
import com.example.reviewsensebackend.ingestion.repository.UploadedFileRepository;
import com.example.reviewsensebackend.ingestion.storage.FileStoragePort;
import com.example.reviewsensebackend.ingestion.storage.StorageException;
import com.example.reviewsensebackend.ingestion.validation.IngestionErrorCodes;
import com.example.reviewsensebackend.ingestion.validation.RowReasonCode;
import com.example.reviewsensebackend.ingestion.validation.RowValidationResult;
import com.example.reviewsensebackend.ingestion.validation.RowValidator;
import com.example.reviewsensebackend.reviews.dto.CanonicalReviewDto;
import com.example.reviewsensebackend.reviews.dto.ImportResult;
import com.example.reviewsensebackend.reviews.service.ReviewImportService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class IngestionJobService {

    private static final Logger log = LoggerFactory.getLogger(IngestionJobService.class);

    private static final int MAX_RAW_ROW_LENGTH = 500;
    private static final int MAX_REASON_CODE_LENGTH = 48;
    private static final int MAX_REASON_MESSAGE_LENGTH = 500;
    private static final int MAX_ERROR_CODE_LENGTH = 64;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 1000;

    private final IngestionJobRepository ingestionJobRepository;
    private final UploadedFileRepository uploadedFileRepository;
    private final ColumnMappingRepository columnMappingRepository;
    private final RejectedRowRepository rejectedRowRepository;
    private final FileStoragePort fileStoragePort;
    private final CsvParser csvParser;
    private final RowValidator rowValidator;
    private final ReviewImportService reviewImportService;
    private final IngestionProperties properties;
    private final IngestionMapper ingestionMapper;
    private final TenantContextResolver tenantContextResolver;
    private final PaginationSupport paginationSupport;
    private final TransactionTemplate transactionTemplate;

    public IngestionJobService(
            IngestionJobRepository ingestionJobRepository,
            UploadedFileRepository uploadedFileRepository,
            ColumnMappingRepository columnMappingRepository,
            RejectedRowRepository rejectedRowRepository,
            FileStoragePort fileStoragePort,
            CsvParser csvParser,
            RowValidator rowValidator,
            ReviewImportService reviewImportService,
            IngestionProperties properties,
            IngestionMapper ingestionMapper,
            TenantContextResolver tenantContextResolver,
            PaginationSupport paginationSupport,
            PlatformTransactionManager transactionManager
    ) {
        this.ingestionJobRepository = ingestionJobRepository;
        this.uploadedFileRepository = uploadedFileRepository;
        this.columnMappingRepository = columnMappingRepository;
        this.rejectedRowRepository = rejectedRowRepository;
        this.fileStoragePort = fileStoragePort;
        this.csvParser = csvParser;
        this.rowValidator = rowValidator;
        this.reviewImportService = reviewImportService;
        this.properties = properties;
        this.ingestionMapper = ingestionMapper;
        this.tenantContextResolver = tenantContextResolver;
        this.paginationSupport = paginationSupport;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    public ConfirmResult confirm(UUID fileId) {
        TenantContext tenant = tenantContextResolver.requireWriter();
        UUID tenantId = tenant.tenantId();

        ConfirmDecision decision = transactionTemplate.execute(status -> prepareConfirm(tenantId, fileId));
        if (decision == null) {
            throw new IllegalStateException("Confirm decision was not produced");
        }
        if (!decision.process()) {
            return new ConfirmResult(decision.existingJob(), false);
        }

        IngestionJob job = processJob(tenantId, decision.jobId());
        return new ConfirmResult(ingestionMapper.toIngestionJobResponse(job), true);
    }

    @Transactional(readOnly = true)
    public IngestionJobResponse getJob(UUID jobId) {
        TenantContext tenant = tenantContextResolver.current();
        IngestionJob job = ingestionJobRepository.findByIdAndTenantId(jobId, tenant.tenantId())
                .orElseThrow(() -> ApiException.notFound("INGESTION_JOB_NOT_FOUND", "Ingestion job not found"));
        return ingestionMapper.toIngestionJobResponse(job);
    }

    @Transactional(readOnly = true)
    public PageResponse<RejectedRowResponse> getRejections(
            UUID jobId,
            String reasonCode,
            Integer page,
            Integer size
    ) {
        TenantContext tenant = tenantContextResolver.current();
        Pageable pageable = paginationSupport.forRejections(page, size);

        if (reasonCode != null && !IngestionErrorCodes.isKnownRowReason(reasonCode)) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Request validation failed",
                    List.of(new ApiFieldError("reasonCode", "VALIDATION_ERROR", "Unknown reasonCode"))
            );
        }

        ingestionJobRepository.findByIdAndTenantId(jobId, tenant.tenantId())
                .orElseThrow(() -> ApiException.notFound("INGESTION_JOB_NOT_FOUND", "Ingestion job not found"));

        Page<RejectedRow> rows = reasonCode == null
                ? rejectedRowRepository.findByTenantIdAndIngestionJobId(tenant.tenantId(), jobId, pageable)
                : rejectedRowRepository.findByTenantIdAndIngestionJobIdAndReasonCode(
                        tenant.tenantId(), jobId, reasonCode, pageable
                );
        return PageResponse.from(rows.map(ingestionMapper::toRejectedRowResponse));
    }

    private ConfirmDecision prepareConfirm(UUID tenantId, UUID fileId) {
        UploadedFile file = uploadedFileRepository.findByIdAndTenantIdForUpdate(fileId, tenantId)
                .orElseThrow(() -> ApiException.notFound("UPLOAD_NOT_FOUND", "Uploaded file not found"));

        List<ColumnMapping> mappings = columnMappingRepository.findByTenantIdAndUploadedFileId(tenantId, fileId);
        boolean hasReviewTextMapping = mappings.stream()
                .anyMatch(mapping -> mapping.getTargetField() == TargetField.REVIEW_TEXT);
        if (!hasReviewTextMapping) {
            throw ApiException.unprocessable(
                    "MAPPING_REQUIRED",
                    "A column mapping with REVIEW_TEXT is required before confirming ingestion"
            );
        }

        Optional<IngestionJob> existing = ingestionJobRepository
                .findByTenantIdAndUploadedFileId(tenantId, fileId);
        if (existing.isPresent()) {
            IngestionJob job = existing.get();
            if (job.getStatus() != IngestionStatus.FAILED) {
                return new ConfirmDecision(job.getId(), false, ingestionMapper.toIngestionJobResponse(job));
            }
            rejectedRowRepository.deleteByTenantIdAndIngestionJobId(tenantId, job.getId());
            job.resetForRetry();
            IngestionJob saved = ingestionJobRepository.saveAndFlush(job);
            return new ConfirmDecision(saved.getId(), true, null);
        }

        IngestionJob job = new IngestionJob(tenantId, file.getSourceId(), fileId);
        IngestionJob saved = ingestionJobRepository.saveAndFlush(job);
        return new ConfirmDecision(saved.getId(), true, null);
    }

    private IngestionJob processJob(UUID tenantId, UUID jobId) {
        try {
            LoadedFile loaded = transactionTemplate.execute(status -> beginValidation(tenantId, jobId));
            if (loaded == null) {
                throw new IllegalStateException("Validation inputs were not loaded");
            }

            CsvParseResult parsed = readAndParse(loaded.file());
            List<ValidRow> validRows = new ArrayList<>();
            List<PendingRejection> validationRejections = new ArrayList<>();
            validateRows(loaded, parsed, validRows, validationRejections, jobId);

            int received = parsed.dataRowCount();
            int validatedRejected = validationRejections.size();
            transactionTemplate.executeWithoutResult(status -> {
                IngestionJob job = requireJob(tenantId, jobId);
                job.setStatus(IngestionStatus.PROCESSING);
                job.setReceivedCount(received);
                job.setRejectedCount(validatedRejected);
                ingestionJobRepository.save(job);
                saveRejections(tenantId, jobId, validationRejections);
            });

            int accepted = 0;
            int duplicates = 0;
            int rejected = validatedRejected;
            int batchSize = Math.max(1, properties.getImportBatchSize());
            for (int offset = 0; offset < validRows.size(); offset += batchSize) {
                int end = Math.min(offset + batchSize, validRows.size());
                List<ValidRow> batchRows = validRows.subList(offset, end);
                List<CanonicalReviewDto> batchDtos = new ArrayList<>(batchRows.size());
                for (ValidRow row : batchRows) {
                    batchDtos.add(row.canonicalReview());
                }

                ImportResult result;
                try {
                    result = reviewImportService.importReviews(tenantId, loaded.file().getSourceId(), batchDtos);
                } catch (RuntimeException exception) {
                    log.error(
                            "Review import failed for ingestion job {} at batch offset {}",
                            jobId,
                            offset,
                            exception
                    );
                    throw new JobFailureException(
                            IngestionErrorCodes.IMPORT_FAILED,
                            "Review import failed"
                    );
                }
                if (result == null) {
                    throw new JobFailureException(IngestionErrorCodes.IMPORT_FAILED, "Review import failed");
                }
                int accounted = result.acceptedCount() + result.duplicateCount() + result.rejectedCount();
                if (accounted != batchRows.size()) {
                    log.error(
                            "Review import returned inconsistent counts for ingestion job {}: submitted {}, accounted {}",
                            jobId,
                            batchRows.size(),
                            accounted
                    );
                    throw new JobFailureException(
                            IngestionErrorCodes.IMPORT_FAILED,
                            "Review import returned inconsistent results"
                    );
                }

                accepted += result.acceptedCount();
                duplicates += result.duplicateCount();
                rejected += result.rejectedCount();
                List<PendingRejection> importRejections = mapImportRejections(result, batchRows, parsed);

                final int acceptedSnapshot = accepted;
                final int duplicatesSnapshot = duplicates;
                final int rejectedSnapshot = rejected;
                transactionTemplate.executeWithoutResult(status -> {
                    IngestionJob job = requireJob(tenantId, jobId);
                    job.setReceivedCount(received);
                    job.setAcceptedCount(acceptedSnapshot);
                    job.setDuplicateCount(duplicatesSnapshot);
                    job.setRejectedCount(rejectedSnapshot);
                    ingestionJobRepository.save(job);
                    saveRejections(tenantId, jobId, importRejections);
                });
            }

            final int totalAccepted = accepted;
            final int totalDuplicates = duplicates;
            final int totalRejected = rejected;
            IngestionJob finished = transactionTemplate.execute(status -> {
                IngestionJob job = requireJob(tenantId, jobId);
                job.setReceivedCount(received);
                job.setAcceptedCount(totalAccepted);
                job.setDuplicateCount(totalDuplicates);
                job.setRejectedCount(totalRejected);
                if (totalRejected == 0) {
                    job.setStatus(IngestionStatus.COMPLETED);
                    job.setErrorCode(null);
                    job.setErrorMessage(null);
                } else if (totalAccepted > 0) {
                    job.setStatus(IngestionStatus.PARTIALLY_COMPLETED);
                    job.setErrorCode(null);
                    job.setErrorMessage(null);
                } else {
                    job.setStatus(IngestionStatus.FAILED);
                    job.setErrorCode(IngestionErrorCodes.IMPORT_FAILED);
                    job.setErrorMessage("No reviews could be imported; all rows were rejected");
                }
                job.setCompletedAt(Instant.now());
                return ingestionJobRepository.saveAndFlush(job);
            });
            if (finished == null) {
                throw new IllegalStateException("Ingestion job finalisation returned no result");
            }
            return finished;
        } catch (JobFailureException exception) {
            log.warn("Ingestion job {} failed with code {}", jobId, exception.getErrorCode());
            return markFailed(tenantId, jobId, exception.getErrorCode(), exception.getMessage());
        } catch (Exception exception) {
            log.error("Unexpected error while processing ingestion job {}", jobId, exception);
            return markFailed(
                    tenantId,
                    jobId,
                    IngestionErrorCodes.INTERNAL_ERROR,
                    "Unexpected error while processing ingestion job"
            );
        }
    }

    private LoadedFile beginValidation(UUID tenantId, UUID jobId) {
        IngestionJob job = requireJob(tenantId, jobId);
        job.setStatus(IngestionStatus.VALIDATING);
        if (job.getStartedAt() == null) {
            job.setStartedAt(Instant.now());
        }
        job.setCompletedAt(null);
        job.setErrorCode(null);
        job.setErrorMessage(null);
        ingestionJobRepository.save(job);

        UploadedFile file = uploadedFileRepository.findByIdAndTenantId(job.getUploadedFileId(), tenantId)
                .orElseThrow(() -> new JobFailureException(
                        IngestionErrorCodes.MISSING_MAPPING,
                        "Uploaded file for this job is missing"
                ));

        List<ColumnMapping> mappings = columnMappingRepository.findByTenantIdAndUploadedFileId(tenantId, file.getId());
        Map<String, Integer> indexByName = new HashMap<>();
        int expectedColumnCount = 0;
        if (file.getDetectedColumns() != null) {
            expectedColumnCount = file.getDetectedColumns().size();
            for (DetectedColumn column : file.getDetectedColumns()) {
                indexByName.putIfAbsent(column.name(), column.index());
            }
        }

        Map<TargetField, Integer> columnIndexes = new EnumMap<>(TargetField.class);
        for (ColumnMapping mapping : mappings) {
            Integer index = indexByName.get(mapping.getSourceColumn());
            if (index == null) {
                throw new JobFailureException(
                        IngestionErrorCodes.MISSING_MAPPING,
                        "Column mapping references an unknown source column"
                );
            }
            columnIndexes.put(mapping.getTargetField(), index);
        }
        if (!columnIndexes.containsKey(TargetField.REVIEW_TEXT)) {
            throw new JobFailureException(
                    IngestionErrorCodes.MISSING_MAPPING,
                    "A REVIEW_TEXT column mapping is required"
            );
        }
        return new LoadedFile(file, columnIndexes, expectedColumnCount);
    }

    private CsvParseResult readAndParse(UploadedFile file) {
        byte[] content;
        try {
            content = fileStoragePort.get(file.getObjectKey());
        } catch (StorageException exception) {
            log.warn("Stored file object could not be read for uploaded file {}", file.getId());
            throw new JobFailureException(IngestionErrorCodes.STORAGE_ERROR, "Stored file could not be read");
        }
        try {
            return csvParser.parse(content, properties.getSampleRows());
        } catch (IngestionFileException exception) {
            throw new JobFailureException(exception.getErrorCode(), exception.getMessage());
        }
    }

    private void validateRows(
            LoadedFile loaded,
            CsvParseResult parsed,
            List<ValidRow> validRows,
            List<PendingRejection> rejections,
            UUID jobId
    ) {
        List<CsvRow> dataRows = parsed.dataRows();
        for (int i = 0; i < dataRows.size(); i++) {
            CsvRow row = dataRows.get(i);
            int rowNumber = i + 2;
            try {
                RowValidationResult result = rowValidator.validate(
                        row.cells(),
                        loaded.expectedColumnCount(),
                        loaded.columnIndexes()
                );
                if (result.valid()) {
                    validRows.add(new ValidRow(rowNumber, i, result.canonicalReview()));
                } else {
                    rejections.add(new PendingRejection(
                            rowNumber,
                            result.reasonCode().name(),
                            truncate(result.message() == null ? "Row is invalid" : result.message(), MAX_REASON_MESSAGE_LENGTH),
                            rawRow(row.cells())
                    ));
                }
            } catch (RuntimeException exception) {
                log.warn(
                        "Unexpected validation error for ingestion job {} at row {}: {}",
                        jobId,
                        rowNumber,
                        exception.getClass().getSimpleName()
                );
                rejections.add(new PendingRejection(
                        rowNumber,
                        RowReasonCode.UNKNOWN_ROW_ERROR.name(),
                        "Row could not be validated",
                        rawRow(row.cells())
                ));
            }
        }
    }

    private List<PendingRejection> mapImportRejections(
            ImportResult result,
            List<ValidRow> batchRows,
            CsvParseResult parsed
    ) {
        List<PendingRejection> rejections = new ArrayList<>();
        if (result.rejectedItems() == null) {
            return rejections;
        }
        List<CsvRow> dataRows = parsed.dataRows();
        for (ImportResult.RejectedItem item : result.rejectedItems()) {
            if (item == null || item.inputIndex() < 0 || item.inputIndex() >= batchRows.size()) {
                continue;
            }
            ValidRow validRow = batchRows.get(item.inputIndex());
            String reasonCode = item.reasonCode() == null || item.reasonCode().isBlank()
                    ? RowReasonCode.UNKNOWN_ROW_ERROR.name()
                    : truncate(item.reasonCode(), MAX_REASON_CODE_LENGTH);
            String reasonMessage = item.message() == null || item.message().isBlank()
                    ? "Row rejected by review import"
                    : truncate(item.message(), MAX_REASON_MESSAGE_LENGTH);
            List<String> rawCells = dataRows.get(validRow.sourceIndex()).cells();
            rejections.add(new PendingRejection(
                    validRow.rowNumber(),
                    reasonCode,
                    reasonMessage,
                    rawRow(rawCells)
            ));
        }
        return rejections;
    }

    private void saveRejections(UUID tenantId, UUID jobId, List<PendingRejection> rejections) {
        if (rejections.isEmpty()) {
            return;
        }
        List<RejectedRow> entities = new ArrayList<>(rejections.size());
        for (PendingRejection rejection : rejections) {
            entities.add(new RejectedRow(
                    tenantId,
                    jobId,
                    rejection.rowNumber(),
                    rejection.reasonCode(),
                    rejection.reasonMessage(),
                    rejection.rawRow()
            ));
        }
        rejectedRowRepository.saveAll(entities);
    }

    private IngestionJob markFailed(UUID tenantId, UUID jobId, String errorCode, String errorMessage) {
        IngestionJob failed = transactionTemplate.execute(status -> {
            IngestionJob job = requireJob(tenantId, jobId);
            String code = errorCode == null || errorCode.isBlank()
                    ? IngestionErrorCodes.INTERNAL_ERROR
                    : errorCode;
            String message = errorMessage == null || errorMessage.isBlank()
                    ? "Ingestion job failed"
                    : errorMessage;
            job.setStatus(IngestionStatus.FAILED);
            job.setErrorCode(truncate(code, MAX_ERROR_CODE_LENGTH));
            job.setErrorMessage(truncate(message, MAX_ERROR_MESSAGE_LENGTH));
            if (job.getStartedAt() == null) {
                job.setStartedAt(Instant.now());
            }
            job.setCompletedAt(Instant.now());
            return ingestionJobRepository.saveAndFlush(job);
        });
        if (failed == null) {
            throw new IllegalStateException("Failed ingestion job state was not persisted");
        }
        return failed;
    }

    private IngestionJob requireJob(UUID tenantId, UUID jobId) {
        return ingestionJobRepository.findByIdAndTenantId(jobId, tenantId)
                .orElseThrow(() -> new IllegalStateException("Ingestion job not found for processing"));
    }

    private String rawRow(List<String> cells) {
        if (cells == null || cells.isEmpty()) {
            return "";
        }
        return truncate(String.join("|", cells), MAX_RAW_ROW_LENGTH);
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLength ? value : value.substring(0, maxLength);
    }

    public record ConfirmResult(IngestionJobResponse job, boolean accepted) {
    }

    private record ConfirmDecision(UUID jobId, boolean process, IngestionJobResponse existingJob) {
    }

    private record LoadedFile(UploadedFile file, Map<TargetField, Integer> columnIndexes, int expectedColumnCount) {
    }

    private record ValidRow(int rowNumber, int sourceIndex, CanonicalReviewDto canonicalReview) {
    }

    private record PendingRejection(int rowNumber, String reasonCode, String reasonMessage, String rawRow) {
    }

    private static final class JobFailureException extends RuntimeException {

        private final String errorCode;

        private JobFailureException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        String getErrorCode() {
            return errorCode;
        }
    }
}
