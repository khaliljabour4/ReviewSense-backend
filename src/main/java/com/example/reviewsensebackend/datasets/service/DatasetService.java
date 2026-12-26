package com.example.reviewsensebackend.datasets.service;

import com.example.reviewsensebackend.datasets.dto.DatasetResponse;
import com.example.reviewsensebackend.datasets.dto.MappingRequest;
import com.example.reviewsensebackend.datasets.entity.Dataset;
import com.example.reviewsensebackend.datasets.entity.DatasetStatus;
import com.example.reviewsensebackend.datasets.repository.DatasetRepository;
import com.example.reviewsensebackend.ingestion.storage.CsvObjectStorage;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvReviewParser;
import com.example.reviewsensebackend.ingestion.parser.csv.CsvSummary;
import com.example.reviewsensebackend.workspaces.entity.Workspace;
import com.example.reviewsensebackend.workspaces.service.WorkspaceService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.*;

@Service
@RequiredArgsConstructor
public class DatasetService {
    private static final Set<String> ALLOWED_FIELDS = Set.of(
            "reviewText", "rating", "reviewDate", "externalId", "language", "productName");

    private final DatasetRepository datasetRepository;
    private final WorkspaceService workspaceService;
    private final CsvReviewParser csvParser;
    private final ObjectMapper objectMapper;
    private final DatasetWorker datasetWorker;
    private final CsvObjectStorage objectStorage;

    @Transactional
    public DatasetResponse upload(UUID workspaceId, String email, MultipartFile file, String requestedName) {
        Workspace workspace = workspaceService.getOwned(workspaceId, email);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A non-empty CSV file is required");
        }
        String fileName = Optional.ofNullable(file.getOriginalFilename()).orElse("reviews.csv");
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".csv")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Only CSV files are supported");
        }
        CsvSummary parsed;
        try (InputStreamReader reader = new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8)) {
            parsed = csvParser.parse(reader, ignored -> {});
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Could not read the uploaded CSV", exception);
        }
        Map<String, String> mapping = autoMap(parsed.headers());
        DatasetStatus status = mapping.containsValue("reviewText")
                ? DatasetStatus.READY : DatasetStatus.NEEDS_MAPPING;
        UUID datasetId = UUID.randomUUID();
        String objectKey = workspace.getId() + "/" + datasetId + ".csv";
        try (var input = file.getInputStream()) {
            objectStorage.putObject(objectKey, input, file.getSize());
        } catch (Exception exception) {
            try {
                objectStorage.deleteObject(objectKey);
            } catch (RuntimeException ignored) {
                // Best-effort cleanup when an upload fails partway through.
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not store the uploaded CSV", exception);
        }
        try {
            Dataset dataset = new Dataset(datasetId, workspace.getId(),
                    requestedName == null || requestedName.isBlank() ? fileName : requestedName.trim(),
                    fileName, objectKey, objectMapper.writeValueAsString(parsed.headers()),
                    objectMapper.writeValueAsString(mapping), status, Math.toIntExact(parsed.rowCount()));
            return DatasetResponse.from(datasetRepository.save(dataset), objectMapper);
        } catch (Exception exception) {
            try {
                objectStorage.deleteObject(objectKey);
            } catch (RuntimeException ignored) {
                // Best-effort cleanup if dataset metadata could not be persisted.
            }
            if (exception instanceof ResponseStatusException responseStatusException) {
                throw responseStatusException;
            }
            throw new IllegalStateException("Could not save uploaded dataset metadata", exception);
        }
    }

    @Transactional(readOnly = true)
    public List<DatasetResponse> list(UUID workspaceId, String email) {
        workspaceService.getOwned(workspaceId, email);
        return datasetRepository.findByWorkspaceIdOrderByCreatedAtDesc(workspaceId).stream()
                .map(dataset -> DatasetResponse.from(dataset, objectMapper)).toList();
    }

    @Transactional(readOnly = true)
    public DatasetResponse get(UUID datasetId, String email) {
        return DatasetResponse.from(getOwned(datasetId, email), objectMapper);
    }

    @Transactional
    public DatasetResponse map(UUID datasetId, String email, MappingRequest request) {
        Dataset dataset = getOwned(datasetId, email);
        if (dataset.getStatus() == DatasetStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A completed dataset cannot be remapped");
        }
        try {
            List<String> headers = objectMapper.readValue(dataset.getHeadersJson(), new TypeReference<>() {});
            Set<String> destinations = new HashSet<>();
            for (var entry : request.mapping().entrySet()) {
                if (!headers.contains(entry.getKey())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown CSV column: " + entry.getKey());
                }
                if (!ALLOWED_FIELDS.contains(entry.getValue())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported review field: " + entry.getValue());
                }
                if (!destinations.add(entry.getValue())) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Each review field can only be mapped once");
                }
            }
            if (!request.mapping().containsValue("reviewText")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A reviewText column mapping is required");
            }
            dataset.setMappingJson(objectMapper.writeValueAsString(request.mapping()));
            dataset.setStatus(DatasetStatus.READY);
            dataset.setError(null);
            return DatasetResponse.from(dataset, objectMapper);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new IllegalStateException("Could not save column mapping", exception);
        }
    }

    @Transactional
    public DatasetResponse process(UUID datasetId, String email) {
        Dataset dataset = getOwned(datasetId, email);
        if (dataset.getStatus() == DatasetStatus.COMPLETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dataset processing is already complete");
        }
        if (dataset.getStatus() == DatasetStatus.QUEUED || dataset.getStatus() == DatasetStatus.PROCESSING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Dataset processing is already in progress");
        }
        if (dataset.getStatus() == DatasetStatus.NEEDS_MAPPING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Map the review text column before processing");
        }
        dataset.setStatus(DatasetStatus.QUEUED);
        dataset.setError(null);
        UUID id = dataset.getId();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                datasetWorker.processAsync(id);
            }
        });
        return DatasetResponse.from(dataset, objectMapper);
    }

    @Transactional(readOnly = true)
    public Dataset getOwned(UUID datasetId, String email) {
        Dataset dataset = datasetRepository.findById(datasetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Dataset not found"));
        workspaceService.getOwned(dataset.getWorkspaceId(), email);
        return dataset;
    }

    private Map<String, String> autoMap(List<String> headers) {
        Map<String, String> known = Map.ofEntries(
                Map.entry("title", "reviewText"),
                Map.entry("review", "reviewText"),
                Map.entry("reviewtext", "reviewText"),
                Map.entry("text", "reviewText"),
                Map.entry("content", "reviewText"),
                Map.entry("body", "reviewText"),
                Map.entry("product", "productName"),
                Map.entry("productname", "productName"),
                Map.entry("repositoryname", "productName"),
                Map.entry("rating", "rating"),
                Map.entry("stars", "rating"),
                Map.entry("date", "reviewDate"),
                Map.entry("reviewdate", "reviewDate"),
                Map.entry("timestamp", "reviewDate"),
                Map.entry("id", "externalId"),
                Map.entry("externalid", "externalId"),
                Map.entry("language", "language"),
                Map.entry("lang", "language")
        );
        Map<String, String> result = new LinkedHashMap<>();
        Set<String> usedTargets = new HashSet<>();
        for (String header : headers) {
            String key = header.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
            String target = known.get(key);
            if (target != null && usedTargets.add(target)) {
                result.put(header, target);
            }
        }
        return result;
    }
}
