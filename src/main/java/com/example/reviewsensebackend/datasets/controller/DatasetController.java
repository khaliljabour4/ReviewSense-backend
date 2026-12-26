package com.example.reviewsensebackend.datasets.controller;

import com.example.reviewsensebackend.datasets.dto.DatasetResponse;
import com.example.reviewsensebackend.datasets.dto.MappingRequest;
import com.example.reviewsensebackend.datasets.service.DatasetService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class DatasetController {
    private final DatasetService datasetService;

    @PostMapping(value = "/workspaces/{workspaceId}/datasets", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public DatasetResponse upload(Authentication auth, @PathVariable UUID workspaceId,
                                  @RequestPart("file") MultipartFile file,
                                  @RequestParam(required = false) String name) {
        return datasetService.upload(workspaceId, auth.getName(), file, name);
    }

    @GetMapping("/workspaces/{workspaceId}/datasets")
    public List<DatasetResponse> list(Authentication auth, @PathVariable UUID workspaceId) {
        return datasetService.list(workspaceId, auth.getName());
    }

    @GetMapping("/datasets/{datasetId}")
    public DatasetResponse get(Authentication auth, @PathVariable UUID datasetId) {
        return datasetService.get(datasetId, auth.getName());
    }

    @PutMapping("/datasets/{datasetId}/mapping")
    public DatasetResponse map(Authentication auth, @PathVariable UUID datasetId,
                               @Valid @RequestBody MappingRequest request) {
        return datasetService.map(datasetId, auth.getName(), request);
    }

    @PostMapping("/datasets/{datasetId}/process")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public DatasetResponse process(Authentication auth, @PathVariable UUID datasetId) {
        return datasetService.process(datasetId, auth.getName());
    }
}
