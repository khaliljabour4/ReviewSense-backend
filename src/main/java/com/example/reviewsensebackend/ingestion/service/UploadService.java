package com.example.reviewsensebackend.ingestion.service;

import com.example.reviewsensebackend.exception.ApiException;
import com.example.reviewsensebackend.ingestion.config.IngestionProperties;
import com.example.reviewsensebackend.ingestion.dto.response.DetectedColumnsResponse;
import com.example.reviewsensebackend.ingestion.dto.response.UploadedFileResponse;
import com.example.reviewsensebackend.ingestion.entity.DataSource;
import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;
import com.example.reviewsensebackend.ingestion.entity.IngestionJob;
import com.example.reviewsensebackend.ingestion.entity.UploadedFile;
import com.example.reviewsensebackend.ingestion.exception.IngestionFileException;
import com.example.reviewsensebackend.ingestion.mapper.IngestionMapper;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvParseResult;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvParser;
import com.example.reviewsensebackend.ingestion.repository.ColumnMappingRepository;
import com.example.reviewsensebackend.ingestion.repository.DataSourceRepository;
import com.example.reviewsensebackend.ingestion.repository.IngestionJobRepository;
import com.example.reviewsensebackend.ingestion.repository.UploadedFileRepository;
import com.example.reviewsensebackend.ingestion.storage.FileStoragePort;
import com.example.reviewsensebackend.ingestion.storage.StorageException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UploadService {

    private static final Logger log = LoggerFactory.getLogger(UploadService.class);

    private static final Set<String> ALLOWED_MIME_TYPES = Set.of(
            "text/csv",
            "text/plain",
            "application/csv"
    );
    private static final int MAX_FILENAME_LENGTH = 255;
    private static final String DEFAULT_ENCODING = "UTF-8";

    private final DataSourceRepository dataSourceRepository;
    private final UploadedFileRepository uploadedFileRepository;
    private final ColumnMappingRepository columnMappingRepository;
    private final IngestionJobRepository ingestionJobRepository;
    private final FileStoragePort fileStoragePort;
    private final CsvParser csvParser;
    private final IngestionProperties properties;
    private final TenantContextResolver tenantContextResolver;
    private final IngestionMapper ingestionMapper;

    public UploadResult upload(UUID sourceId, MultipartFile file) {
        TenantContext tenant = tenantContextResolver.requireWriter();
        UUID tenantId = tenant.tenantId();

        if (sourceId == null) {
            throw ApiException.badRequest("MISSING_MULTIPART_FIELD", "Required multipart field 'sourceId' is missing");
        }
        if (file == null) {
            throw ApiException.badRequest("MISSING_MULTIPART_FIELD", "Required multipart field 'file' is missing");
        }

        DataSource source = dataSourceRepository.findByIdAndTenantId(sourceId, tenantId)
                .orElseThrow(() -> ApiException.notFound("SOURCE_NOT_FOUND", "Data source not found"));

        String displayFilename = sanitizeDisplayFilename(file.getOriginalFilename());
        String mimeType = normalizeMimeType(file.getContentType());
        if (!isAllowedExtension(displayFilename) || !ALLOWED_MIME_TYPES.contains(mimeType)) {
            throw ApiException.unsupportedMediaType(
                    "UNSUPPORTED_FILE_TYPE",
                    "Only UTF-8 CSV files are supported"
            );
        }

        long declaredSize = file.getSize();
        if (declaredSize > properties.maxFileSizeBytes()) {
            throw ApiException.payloadTooLarge("FILE_TOO_LARGE", "Uploaded file exceeds the maximum allowed size");
        }

        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException exception) {
            log.error("Failed to read multipart file for source {}", source.getId(), exception);
            throw ApiException.internalServerError("INTERNAL_ERROR", "Failed to read uploaded file");
        }
        if (content.length == 0) {
            throw ApiException.unprocessable("EMPTY_FILE", "File is empty");
        }
        if (content.length > properties.maxFileSizeBytes()) {
            throw ApiException.payloadTooLarge("FILE_TOO_LARGE", "Uploaded file exceeds the maximum allowed size");
        }

        CsvParseResult parseResult;
        try {
            parseResult = csvParser.parse(content, properties.getSampleRows());
        } catch (IngestionFileException exception) {
            throw ApiException.unprocessable(exception.getErrorCode(), exception.getMessage());
        }

        String checksum = sha256Hex(content);
        Optional<UploadedFile> existing = uploadedFileRepository
                .findByTenantIdAndSourceIdAndChecksum(tenantId, sourceId, checksum);
        if (existing.isPresent()) {
            return new UploadResult(toResponse(existing.get()), false);
        }

        UUID fileId = UUID.randomUUID();
        String objectKey;
        try {
            objectKey = fileStoragePort.put(tenantId, sourceId, fileId, displayFilename, content, mimeType);
        } catch (StorageException exception) {
            log.error("Failed to store uploaded file object for source {}", source.getId(), exception);
            throw ApiException.internalServerError("INTERNAL_ERROR", "Failed to store uploaded file");
        }

        UploadedFile uploadedFile = new UploadedFile();
        uploadedFile.setId(fileId);
        uploadedFile.setTenantId(tenantId);
        uploadedFile.setSourceId(sourceId);
        uploadedFile.setOriginalFilename(displayFilename);
        uploadedFile.setObjectKey(objectKey);
        uploadedFile.setMimeType(mimeType);
        uploadedFile.setSizeBytes(content.length);
        uploadedFile.setChecksum(checksum);
        uploadedFile.setEncoding(DEFAULT_ENCODING);
        uploadedFile.setDelimiter(parseResult.delimiter());
        uploadedFile.setDetectedColumns(new ArrayList<>(parseResult.columns()));
        List<List<String>> sampleRows = new ArrayList<>();
        for (List<String> sampleRow : parseResult.sampleRows()) {
            sampleRows.add(new ArrayList<>(sampleRow));
        }
        uploadedFile.setSampleRows(sampleRows);
        uploadedFile.setDataRowCount(parseResult.dataRowCount());
        uploadedFile.setUploadedBy(tenant.userId());
        Instant now = Instant.now();
        uploadedFile.setUploadedAt(now);
        uploadedFile.setCreatedAt(now);
        uploadedFile.setUpdatedAt(now);

        try {
            UploadedFile saved = uploadedFileRepository.saveAndFlush(uploadedFile);
            return new UploadResult(toResponse(saved), true);
        } catch (DataIntegrityViolationException exception) {
            safeDelete(objectKey);
            Optional<UploadedFile> raced = uploadedFileRepository
                    .findByTenantIdAndSourceIdAndChecksum(tenantId, sourceId, checksum);
            if (raced.isPresent()) {
                return new UploadResult(toResponse(raced.get()), false);
            }
            throw exception;
        } catch (RuntimeException exception) {
            safeDelete(objectKey);
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public UploadedFileResponse getFile(UUID fileId) {
        TenantContext tenant = tenantContextResolver.current();
        UploadedFile file = uploadedFileRepository.findByIdAndTenantId(fileId, tenant.tenantId())
                .orElseThrow(() -> ApiException.notFound("UPLOAD_NOT_FOUND", "Uploaded file not found"));
        return toResponse(file);
    }

    @Transactional(readOnly = true)
    public DetectedColumnsResponse getColumns(UUID fileId) {
        TenantContext tenant = tenantContextResolver.current();
        UploadedFile file = uploadedFileRepository.findByIdAndTenantId(fileId, tenant.tenantId())
                .orElseThrow(() -> ApiException.notFound("UPLOAD_NOT_FOUND", "Uploaded file not found"));

        List<DetectedColumnsResponse.DetectedColumnResponse> columns = new ArrayList<>();
        if (file.getDetectedColumns() != null) {
            for (DetectedColumn column : file.getDetectedColumns()) {
                columns.add(new DetectedColumnsResponse.DetectedColumnResponse(
                        column.index(),
                        column.name(),
                        column.inferredType()
                ));
            }
        }

        List<List<String>> sampleRows = new ArrayList<>();
        if (file.getSampleRows() != null) {
            for (List<String> row : file.getSampleRows()) {
                sampleRows.add(row == null ? List.of() : List.copyOf(row));
            }
        }

        int sampleLimit = properties.getSampleRows();
        return new DetectedColumnsResponse(
                file.getId(),
                file.getEncoding(),
                file.getDelimiter(),
                columns,
                sampleRows,
                sampleRows.size(),
                sampleLimit,
                file.getDataRowCount() > sampleLimit
        );
    }

    public UploadedFileResponse toResponse(UploadedFile file) {
        IngestionJob job = ingestionJobRepository
                .findByTenantIdAndUploadedFileId(file.getTenantId(), file.getId())
                .orElse(null);

        String derivedStatus;
        UUID latestJobId = null;
        if (job != null) {
            latestJobId = job.getId();
            derivedStatus = switch (job.getStatus()) {
                case PENDING, VALIDATING, PROCESSING -> "INGESTING";
                case COMPLETED, PARTIALLY_COMPLETED -> "INGESTED";
                case FAILED -> "FAILED";
            };
        } else if (columnMappingRepository.existsByTenantIdAndUploadedFileId(file.getTenantId(), file.getId())) {
            derivedStatus = "MAPPED";
        } else {
            derivedStatus = "PARSED";
        }
        return ingestionMapper.toUploadedFileResponse(file, derivedStatus, latestJobId);
    }

    private boolean isAllowedExtension(String filename) {
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return false;
        }
        String extension = filename.substring(dot + 1).toLowerCase(Locale.ROOT);
        if (properties.getAllowedExtensions() == null) {
            return false;
        }
        for (String allowed : properties.getAllowedExtensions()) {
            if (allowed != null && allowed.trim().equalsIgnoreCase(extension)) {
                return true;
            }
        }
        return false;
    }

    private String normalizeMimeType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int semicolon = contentType.indexOf(';');
        String base = semicolon >= 0 ? contentType.substring(0, semicolon) : contentType;
        return base.trim().toLowerCase(Locale.ROOT);
    }

    private String sanitizeDisplayFilename(String originalFilename) {
        if (originalFilename == null) {
            return "file";
        }
        String name = originalFilename.replace('\\', '/');
        int slash = name.lastIndexOf('/');
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        StringBuilder cleaned = new StringBuilder();
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (!Character.isISOControl(c)) {
                cleaned.append(c);
            }
        }
        name = cleaned.toString().trim();
        if (name.isEmpty()) {
            return "file";
        }
        if (name.length() > MAX_FILENAME_LENGTH) {
            name = name.substring(name.length() - MAX_FILENAME_LENGTH);
        }
        return name;
    }

    private String sha256Hex(byte[] content) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(content));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is not available", exception);
        }
    }

    private void safeDelete(String objectKey) {
        try {
            fileStoragePort.delete(objectKey);
        } catch (RuntimeException exception) {
            log.warn("Failed to clean up stored object after upload failure", exception);
        }
    }
}
