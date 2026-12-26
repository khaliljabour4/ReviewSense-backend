package com.example.reviewsensebackend.ingestion.parser.csv;

import java.util.List;
import java.util.Map;

public record ParsedCsv(List<String> headers, List<Map<String, String>> rows) {}
