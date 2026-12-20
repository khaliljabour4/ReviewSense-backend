package com.example.reviewsensebackend.ingestion.controller;

import com.example.reviewsensebackend.ingestion.dto.request.CreateDataSourceRequest;
import com.example.reviewsensebackend.ingestion.dto.response.DataSourceResponse;
import com.example.reviewsensebackend.ingestion.dto.response.PageResponse;
import com.example.reviewsensebackend.ingestion.service.DataSourceService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/sources")
@RequiredArgsConstructor
public class DataSourceController {

    private final DataSourceService dataSourceService;

    @PostMapping
    public ResponseEntity<DataSourceResponse> create(@Valid @RequestBody CreateDataSourceRequest request) {
        DataSourceResponse response = dataSourceService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/sources/" + response.id())).body(response);
    }

    @GetMapping
    public PageResponse<DataSourceResponse> list(
            @RequestParam(required = false) Integer page,
            @RequestParam(required = false) Integer size
    ) {
        return dataSourceService.list(page, size);
    }
}
