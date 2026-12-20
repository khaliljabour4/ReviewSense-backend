package com.example.reviewsensebackend.ingestion.validation;

public final class IngestionErrorCodes {

    private IngestionErrorCodes() {
    }

    public static final String EMPTY_FILE = "EMPTY_FILE";
    public static final String UNSUPPORTED_FILE_TYPE = "UNSUPPORTED_FILE_TYPE";
    public static final String FILE_TOO_LARGE = "FILE_TOO_LARGE";
    public static final String UNSUPPORTED_ENCODING = "UNSUPPORTED_ENCODING";
    public static final String MALFORMED_CSV = "MALFORMED_CSV";
    public static final String MALFORMED_XLSX = "MALFORMED_XLSX";
    public static final String MISSING_MAPPING = "MISSING_MAPPING";
    public static final String STORAGE_ERROR = "STORAGE_ERROR";
    public static final String IMPORT_FAILED = "IMPORT_FAILED";
    public static final String INTERNAL_ERROR = "INTERNAL_ERROR";

    public static boolean isKnownRowReason(String value) {
        if (value == null || value.isBlank()) {
            return false;
        }
        for (RowReasonCode code : RowReasonCode.values()) {
            if (code.name().equals(value)) {
                return true;
            }
        }
        return false;
    }
}
