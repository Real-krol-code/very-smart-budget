package org.example.common.api;

import org.springframework.http.HttpStatus;

import java.util.List;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;
    private final List<ApiError.FieldViolation> details;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, List.of());
    }

    private ApiException(HttpStatus status, String code, String message,
                         List<ApiError.FieldViolation> details) {
        super(message);
        this.status = status;
        this.code = code;
        this.details = details;
    }

    public static ApiException invalid(String field, String reason, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", message,
                List.of(new ApiError.FieldViolation(field, reason)));
    }

    public static ApiException violation(String field, String reason, String message) {
        return new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "VALIDATION_FAILED", message,
                List.of(new ApiError.FieldViolation(field, reason)));
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    public List<ApiError.FieldViolation> details() {
        return details;
    }
}
