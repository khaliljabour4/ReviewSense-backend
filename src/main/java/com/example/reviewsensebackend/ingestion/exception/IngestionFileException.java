package com.example.reviewsensebackend.ingestion.exception;

import lombok.Getter;

@Getter
public class IngestionFileException extends RuntimeException {

    private final String errorCode;

    public IngestionFileException(String errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }
}
