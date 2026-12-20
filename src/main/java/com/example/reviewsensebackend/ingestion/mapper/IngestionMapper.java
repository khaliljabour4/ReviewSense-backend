package com.example.reviewsensebackend.ingestion.mapper;

import com.example.reviewsensebackend.ingestion.dto.response.ColumnMappingResponse;
import com.example.reviewsensebackend.ingestion.dto.response.DataSourceResponse;
import com.example.reviewsensebackend.ingestion.dto.response.IngestionJobResponse;
import com.example.reviewsensebackend.ingestion.dto.response.RejectedRowResponse;
import com.example.reviewsensebackend.ingestion.dto.response.UploadedFileResponse;
import com.example.reviewsensebackend.ingestion.entity.ColumnMapping;
import com.example.reviewsensebackend.ingestion.entity.DataSource;
import com.example.reviewsensebackend.ingestion.entity.IngestionJob;
import com.example.reviewsensebackend.ingestion.entity.RejectedRow;
import com.example.reviewsensebackend.ingestion.entity.UploadedFile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.UUID;

@Component
public class IngestionMapper {

    public DataSourceResponse toDataSourceResponse(DataSource source) {
        return new DataSourceResponse(
                source.getId(),
                source.getName(),
                source.getType().name(),
                source.getDescription(),
                source.getCreatedAt(),
                source.getUpdatedAt()
        );
    }

    public UploadedFileResponse toUploadedFileResponse(
            UploadedFile file,
            String derivedStatus,
            UUID latestJobId
    ) {
        return new UploadedFileResponse(
                file.getId(),
                file.getSourceId(),
                file.getOriginalFilename(),
                file.getMimeType(),
                file.getSizeBytes(),
                file.getChecksum(),
                file.getEncoding(),
                file.getDelimiter(),
                derivedStatus,
                file.getUploadedAt(),
                latestJobId,
                file.getCreatedAt(),
                file.getUpdatedAt()
        );
    }

    public ColumnMappingResponse toColumnMappingResponse(UUID fileId, List<ColumnMapping> mappings) {
        List<ColumnMappingResponse.MappingItem> items = mappings.stream()
                .map(mapping -> new ColumnMappingResponse.MappingItem(
                        mapping.getSourceColumn(),
                        mapping.getTargetField().name(),
                        mapping.isRequired()
                ))
                .toList();
        return new ColumnMappingResponse(fileId, items);
    }

    public IngestionJobResponse toIngestionJobResponse(IngestionJob job) {
        return new IngestionJobResponse(
                job.getId(),
                job.getUploadedFileId(),
                job.getSourceId(),
                job.getStatus().name(),
                job.getReceivedCount(),
                job.getAcceptedCount(),
                job.getRejectedCount(),
                job.getDuplicateCount(),
                job.getErrorCode(),
                job.getErrorMessage(),
                job.getStartedAt(),
                job.getCompletedAt(),
                job.getCreatedAt(),
                job.getUpdatedAt()
        );
    }

    public RejectedRowResponse toRejectedRowResponse(RejectedRow row) {
        return new RejectedRowResponse(
                row.getRowNumber(),
                row.getReasonCode(),
                row.getReasonMessage(),
                row.getRawRow(),
                row.getCreatedAt()
        );
    }
}
