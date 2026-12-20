package com.example.reviewsensebackend.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

import java.util.List;

@Getter
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;
    private final List<ApiFieldError> fieldErrors;

    public ApiException(HttpStatus status, String errorCode, String message) {
        this(status, errorCode, message, List.of());
    }

    public ApiException(HttpStatus status, String errorCode, String message, List<ApiFieldError> fieldErrors) {
        super(message);
        this.status = status;
        this.errorCode = errorCode;
        this.fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public static ApiException badRequest(String errorCode, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, errorCode, message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", message);
    }

    public static ApiException forbidden(String message) {
        return new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }

    public static ApiException notFound(String errorCode, String message) {
        return new ApiException(HttpStatus.NOT_FOUND, errorCode, message);
    }

    public static ApiException conflict(String errorCode, String message) {
        return new ApiException(HttpStatus.CONFLICT, errorCode, message);
    }

    public static ApiException payloadTooLarge(String errorCode, String message) {
        return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, errorCode, message);
    }

    public static ApiException unsupportedMediaType(String errorCode, String message) {
        return new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, errorCode, message);
    }

    public static ApiException internalServerError(String errorCode, String message) {
        return new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, errorCode, message);
    }

    public static ApiException unprocessable(String errorCode, String message) {
        return new ApiException(HttpStatus.valueOf(422), errorCode, message);
    }

    public static ApiException unprocessable(String errorCode, String message, List<ApiFieldError> fieldErrors) {
        return new ApiException(HttpStatus.valueOf(422), errorCode, message, fieldErrors);
    }
}
