package com.example.reviewsensebackend.datasets.dto;

import jakarta.validation.constraints.NotEmpty;
import java.util.Map;

public record MappingRequest(@NotEmpty Map<String, String> mapping) {}
