package com.example.reviewsensebackend.ingestion.parser.csv;

import java.util.List;

public record CsvSummary(List<String> headers, long rowCount) {}
