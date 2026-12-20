package com.example.reviewsensebackend.ingestion.controller;

import com.example.reviewsensebackend.ingestion.dto.request.SaveMappingRequest;
import com.example.reviewsensebackend.ingestion.dto.response.ColumnMappingResponse;
import com.example.reviewsensebackend.ingestion.dto.response.DetectedColumnsResponse;
import com.example.reviewsensebackend.ingestion.dto.response.IngestionJobResponse;
import com.example.reviewsensebackend.ingestion.dto.response.UploadedFileResponse;
import com.example.reviewsensebackend.ingestion.service.ColumnMappingService;
import com.example.reviewsensebackend.ingestion.service.IngestionJobService;
import com.example.reviewsensebackend.ingestion.service.UploadResult;
import com.example.reviewsensebackend.ingestion.service.UploadService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/uploads")
@RequiredArgsConstructor
public class UploadController {

    private final UploadService uploadService;
    private final ColumnMappingService columnMappingService;
    private final IngestionJobService ingestionJobService;

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<UploadedFileResponse> upload(
            @RequestParam UUID sourceId,
            @RequestPart("file") MultipartFile file
    ) {
        UploadResult result = uploadService.upload(sourceId, file);
        HttpStatus status = result.created() ? HttpStatus.CREATED : HttpStatus.OK;
        return ResponseEntity.status(status)
                .location(URI.create("/api/v1/uploads/" + result.file().id()))
                .body(result.file());
    }

    @GetMapping("/{fileId}")
    public UploadedFileResponse getFile(@PathVariable UUID fileId) {
        return uploadService.getFile(fileId);
    }

    @GetMapping("/{fileId}/columns")
    public DetectedColumnsResponse getColumns(@PathVariable UUID fileId) {
        return uploadService.getColumns(fileId);
    }

    @PutMapping("/{fileId}/mapping")
    public ColumnMappingResponse saveMapping(
            @PathVariable UUID fileId,
            @Valid @RequestBody SaveMappingRequest request
    ) {
        return columnMappingService.saveMapping(fileId, request);
    }

    @PostMapping("/{fileId}/confirm")
    public ResponseEntity<IngestionJobResponse> confirm(@PathVariable UUID fileId) {
        IngestionJobService.ConfirmResult result = ingestionJobService.confirm(fileId);
        if (result.accepted()) {
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .location(URI.create("/api/v1/ingestion-jobs/" + result.job().id()))
                    .body(result.job());
        }
        return ResponseEntity.ok(result.job());
    }
}
