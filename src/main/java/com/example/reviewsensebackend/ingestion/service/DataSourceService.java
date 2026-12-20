package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.exception.ApiFieldError;
import com.example.reviewsensebackend.ingestion.dto.request.CreateDataSourceRequest;
import com.example.reviewsensebackend.ingestion.dto.response.DataSourceResponse;
import com.example.reviewsensebackend.ingestion.dto.response.PageResponse;
import com.example.reviewsensebackend.ingestion.entity.DataSource;
import com.example.reviewsensebackend.ingestion.entity.SourceType;
import com.example.reviewsensebackend.ingestion.mapper.IngestionMapper;
import com.example.reviewsensebackend.ingestion.repository.DataSourceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DataSourceService {

    private static final int MAX_NAME_LENGTH = 150;
    private static final int MAX_DESCRIPTION_LENGTH = 500;

    private final DataSourceRepository dataSourceRepository;
    private final TenantContextResolver tenantContextResolver;
    private final PaginationSupport paginationSupport;
    private final IngestionMapper ingestionMapper;

    @Transactional
    public DataSourceResponse create(CreateDataSourceRequest request) {
        TenantContext tenant = tenantContextResolver.requireWriter();

        String name = request.name() == null ? "" : request.name().trim();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw ApiException.unprocessable(
                    "VALIDATION_ERROR",
                    "Request validation failed",
                    List.of(new ApiFieldError(
                            "name",
                            "VALIDATION_ERROR",
                            "name must be between 1 and " + MAX_NAME_LENGTH + " characters"
                    ))
            );
        }

        SourceType type = parseCreatableType(request.type());
        String description = normalizeDescription(request.description());

        if (dataSourceRepository.existsByTenantIdAndName(tenant.tenantId(), name)) {
            throw ApiException.conflict("SOURCE_NAME_EXISTS", "A data source with this name already exists");
        }

        DataSource source = new DataSource(tenant.tenantId(), name, type, description);
        try {
            source = dataSourceRepository.saveAndFlush(source);
        } catch (DataIntegrityViolationException exception) {
            throw ApiException.conflict("SOURCE_NAME_EXISTS", "A data source with this name already exists");
        }
        return ingestionMapper.toDataSourceResponse(source);
    }

    @Transactional(readOnly = true)
    public PageResponse<DataSourceResponse> list(Integer page, Integer size) {
        TenantContext tenant = tenantContextResolver.current();
        Pageable pageable = paginationSupport.forSources(page, size);
        Page<DataSource> result = dataSourceRepository.findByTenantId(tenant.tenantId(), pageable);
        return PageResponse.from(result.map(ingestionMapper::toDataSourceResponse));
    }

    private SourceType parseCreatableType(String rawType) {
        String value = rawType == null ? "" : rawType.trim();
        SourceType type;
        try {
            type = SourceType.valueOf(value);
        } catch (IllegalArgumentException exception) {
            throw invalidType();
        }
        if (type != SourceType.CSV && type != SourceType.XLSX) {
            throw invalidType();
        }
        return type;
    }

    private ApiException invalidType() {
        return ApiException.unprocessable(
                "VALIDATION_ERROR",
                "Request validation failed",
                List.of(new ApiFieldError(
                        "type",
                        "VALIDATION_ERROR",
                        "type must be CSV or XLSX for ingestion sources"
                ))
        );
    }

    private String normalizeDescription(String description) {
        if (description == null) {
            return null;
        }
        String trimmed = description.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        if (trimmed.length() > MAX_DESCRIPTION_LENGTH) {
            throw ApiException.unprocessable(
                    "VALIDATION_ERROR",
                    "Request validation failed",
                    List.of(new ApiFieldError(
                            "description",
                            "VALIDATION_ERROR",
                            "description must be at most " + MAX_DESCRIPTION_LENGTH + " characters"
                    ))
            );
        }
        return trimmed;
    }
}
