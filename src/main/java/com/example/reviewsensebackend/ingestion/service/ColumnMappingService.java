package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.exception.ApiFieldError;
import com.example.reviewsensebackend.ingestion.dto.request.SaveMappingRequest;
import com.example.reviewsensebackend.ingestion.dto.response.ColumnMappingResponse;
import com.example.reviewsensebackend.ingestion.entity.ColumnMapping;
import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;
import com.example.reviewsensebackend.ingestion.entity.IngestionStatus;
import com.example.reviewsensebackend.ingestion.entity.TargetField;
import com.example.reviewsensebackend.ingestion.entity.UploadedFile;
import com.example.reviewsensebackend.ingestion.mapper.IngestionMapper;
import com.example.reviewsensebackend.ingestion.repository.ColumnMappingRepository;
import com.example.reviewsensebackend.ingestion.repository.IngestionJobRepository;
import com.example.reviewsensebackend.ingestion.repository.UploadedFileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ColumnMappingService {

    private final UploadedFileRepository uploadedFileRepository;
    private final ColumnMappingRepository columnMappingRepository;
    private final IngestionJobRepository ingestionJobRepository;
    private final TenantContextResolver tenantContextResolver;
    private final IngestionMapper ingestionMapper;

    @Transactional
    public ColumnMappingResponse saveMapping(UUID fileId, SaveMappingRequest request) {
        TenantContext tenant = tenantContextResolver.requireWriter();
        UUID tenantId = tenant.tenantId();

        UploadedFile file = uploadedFileRepository.findByIdAndTenantIdForUpdate(fileId, tenantId)
                .orElseThrow(() -> ApiException.notFound("UPLOAD_NOT_FOUND", "Uploaded file not found"));

        ingestionJobRepository.findByTenantIdAndUploadedFileId(tenantId, fileId)
                .filter(job -> job.getStatus() != IngestionStatus.FAILED)
                .ifPresent(job -> {
                    throw ApiException.conflict(
                            "MAPPING_LOCKED",
                            "Column mapping cannot be changed while an ingestion job exists"
                    );
                });

        List<SaveMappingRequest.MappingEntryRequest> entries =
                request == null || request.mappings() == null ? List.of() : request.mappings();
        if (entries.isEmpty()) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "Request validation failed",
                    List.of(new ApiFieldError("mappings", "VALIDATION_ERROR", "mappings must not be empty"))
            );
        }

        Set<String> detectedNames = new HashSet<>();
        if (file.getDetectedColumns() != null) {
            for (DetectedColumn column : file.getDetectedColumns()) {
                detectedNames.add(column.name());
            }
        }

        Map<String, TargetField> plan = new LinkedHashMap<>();
        Set<TargetField> usedTargets = EnumSet.noneOf(TargetField.class);

        for (int i = 0; i < entries.size(); i++) {
            SaveMappingRequest.MappingEntryRequest entry = entries.get(i);
            if (entry == null) {
                throw columnNotFound(i, "");
            }
            String sourceColumn = entry.sourceColumn() == null ? "" : entry.sourceColumn().trim();
            if (sourceColumn.isEmpty() || !detectedNames.contains(sourceColumn)) {
                throw columnNotFound(i, sourceColumn);
            }
            TargetField targetField = parseTargetField(i, entry.targetField());
            if (plan.containsKey(sourceColumn)) {
                throw ApiException.unprocessable(
                        "COLUMN_ALREADY_MAPPED",
                        "Request validation failed",
                        List.of(new ApiFieldError(
                                "mappings[" + i + "].sourceColumn",
                                "COLUMN_ALREADY_MAPPED",
                                "Column '" + sourceColumn + "' is already mapped"
                        ))
                );
            }
            if (usedTargets.contains(targetField)) {
                throw ApiException.unprocessable(
                        "DUPLICATE_TARGET_FIELD",
                        "Request validation failed",
                        List.of(new ApiFieldError(
                                "mappings[" + i + "].targetField",
                                "DUPLICATE_TARGET_FIELD",
                                "Target field '" + targetField.name() + "' is already mapped"
                        ))
                );
            }
            usedTargets.add(targetField);
            plan.put(sourceColumn, targetField);
        }

        if (!usedTargets.contains(TargetField.REVIEW_TEXT)) {
            throw ApiException.unprocessable(
                    "REVIEW_TEXT_REQUIRED",
                    "Request validation failed",
                    List.of(new ApiFieldError(
                            "mappings",
                            "REVIEW_TEXT_REQUIRED",
                            "At least one column must be mapped to REVIEW_TEXT"
                    ))
            );
        }

        columnMappingRepository.deleteByTenantIdAndUploadedFileId(tenantId, fileId);

        List<ColumnMapping> replacements = new ArrayList<>();
        for (Map.Entry<String, TargetField> entry : plan.entrySet()) {
            replacements.add(new ColumnMapping(tenantId, fileId, entry.getKey(), entry.getValue()));
        }
        List<ColumnMapping> saved = columnMappingRepository.saveAllAndFlush(replacements);
        return ingestionMapper.toColumnMappingResponse(fileId, saved);
    }

    private ApiException columnNotFound(int index, String sourceColumn) {
        return ApiException.unprocessable(
                "COLUMN_NOT_FOUND",
                "Request validation failed",
                List.of(new ApiFieldError(
                        "mappings[" + index + "].sourceColumn",
                        "COLUMN_NOT_FOUND",
                        "Column '" + sourceColumn + "' does not exist in the uploaded file"
                ))
        );
    }

    private TargetField parseTargetField(int index, String rawTargetField) {
        String value = rawTargetField == null ? "" : rawTargetField.trim();
        try {
            return TargetField.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw ApiException.unprocessable(
                    "INVALID_TARGET_FIELD",
                    "Request validation failed",
                    List.of(new ApiFieldError(
                            "mappings[" + index + "].targetField",
                            "INVALID_TARGET_FIELD",
                            "Unknown targetField '" + value + "'"
                    ))
            );
        }
    }
}
