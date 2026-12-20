package com.example.reviewsensebackend.ingestion.validation;

public enum RowReasonCode {
    EMPTY_TEXT,
    TEXT_TOO_LONG,
    INVALID_RATING,
    INVALID_REVIEW_DATE,
    INVALID_LANGUAGE,
    EXTERNAL_ID_TOO_LONG,
    ROW_FIELD_COUNT_MISMATCH,
    UNKNOWN_ROW_ERROR,
    UNSUPPORTED_SCHEMA_VERSION
}
