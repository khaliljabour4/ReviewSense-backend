package com.example.reviewsensebackend.ingestion.parser.csv;

import java.util.List;

public record CsvRow(int rowNumber, List<String> cells) {
}
