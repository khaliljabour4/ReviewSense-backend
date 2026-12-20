package com.example.reviewsensebackend.ingestion.parser.csv;

import com.example.reviewsensebackend.ingestion.entity.DetectedColumn;

import java.util.List;

public record CsvParseResult(
        List<String> headers,
        List<DetectedColumn> columns,
        List<CsvRow> dataRows,
        List<List<String>> sampleRows,
        String delimiter,
        boolean truncated
) {
    public int dataRowCount() {
        return dataRows.size();
    }
}
