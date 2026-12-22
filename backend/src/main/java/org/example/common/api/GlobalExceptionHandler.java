package org.example.common.api;

import org.example.auth.application.InvalidCredentialsException;
import org.example.auth.application.RateLimitExceededException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.sql.SQLException;
import java.util.List;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(
            MethodArgumentNotValidException exception
    ) {
        List<ApiError.FieldViolation> details = exception.getBindingResult()
                .getFieldErrors()
                .stream()
                .map(error -> new ApiError.FieldViolation(
                        error.getField(),
                        error.getDefaultMessage()
                ))
                .toList();

        return ResponseEntity.badRequest()
                .body(new ApiError(
                        "INVALID_REQUEST",
                        "Некорректный запрос",
                        details
                ));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadableBody() {
        return ResponseEntity.badRequest()
                .body(new ApiError(
                        "INVALID_REQUEST",
                        "Некорректный запрос",
                        List.of()
                ));
    }

    @ExceptionHandler(InvalidCredentialsException.class)
    public ResponseEntity<ApiError> handleInvalidCredentials() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .body(new ApiError(
                        "UNAUTHORIZED",
                        "Недействительные учётные данные или токен",
                        List.of()
                ));
    }

    @ExceptionHandler(RateLimitExceededException.class)
    public ResponseEntity<ApiError> handleRateLimit(
            RateLimitExceededException exception
    ) {
        return ResponseEntity.status(exception.status())
                .header("Retry-After", String.valueOf(exception.retryAfterSeconds()))
                .body(new ApiError(
                        exception.code(),
                        exception.getMessage(),
                        exception.details()
                ));
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiError> handleApiException(
            ApiException exception
    ) {
        return ResponseEntity.status(exception.status())
                .body(new ApiError(
                        exception.code(),
                        exception.getMessage(),
                        exception.details()
                ));
    }

    @ExceptionHandler(DataAccessException.class)
    public ResponseEntity<ApiError> handleDatabaseException(
            DataAccessException exception
    ) {
        SQLException sqlException = findSqlException(exception);

        String sqlState = sqlException == null
                ? null
                : sqlException.getSQLState();

        if ("P0404".equals(sqlState)) {
            return error(
                    HttpStatus.NOT_FOUND,
                    "NOT_FOUND",
                    "Объект не найден"
            );
        }

        if ("P0409".equals(sqlState)) {
            return error(
                    HttpStatus.CONFLICT,
                    "VERSION_CONFLICT",
                    "Данные уже изменены. Обновите страницу"
            );
        }

        if ("23505".equals(sqlState)) {
            return error(
                    HttpStatus.CONFLICT,
                    "CONFLICT",
                    "Такая запись уже существует"
            );
        }

        if ("P0422".equals(sqlState)) {
            return ResponseEntity.status(422)
                    .body(new ApiError(
                            "BUSINESS_RULE_VIOLATION",
                            "Операция недопустима",
                            List.of(new ApiError.FieldViolation(
                                    "",
                                    businessReason(sqlException.getMessage())
                            ))
                    ));
        }

        if (isDatabaseUnavailable(exception, sqlState)) {
            return error(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "SERVICE_UNAVAILABLE",
                    "Сервис временно недоступен"
            );
        }

        return error(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "INTERNAL_ERROR",
                "Не удалось выполнить операцию"
        );
    }

    private SQLException findSqlException(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sqlException) {
                return sqlException;
            }
        }

        return null;
    }

    private boolean isDatabaseUnavailable(
            DataAccessException exception,
            String sqlState
    ) {
        if (exception instanceof DataAccessResourceFailureException
                || exception instanceof TransientDataAccessResourceException) {
            return true;
        }

        return sqlState != null
                && (sqlState.startsWith("08")
                || sqlState.startsWith("53")
                || "57P01".equals(sqlState)
                || "57P02".equals(sqlState)
                || "57P03".equals(sqlState));
    }

    private String businessReason(String message) {
        if (message == null) {
            return "OPERATION_NOT_ALLOWED";
        }

        for (String reason : List.of(
                "CATEGORY_UNAVAILABLE",
                "BANK_OPERATION_IDENTITY_IMMUTABLE",
                "OWNER_CHANGE_NOT_ALLOWED"
        )) {
            if (message.contains(reason)) {
                return reason;
            }
        }

        return "OPERATION_NOT_ALLOWED";
    }

    private ResponseEntity<ApiError> error(
            HttpStatus status,
            String code,
            String message
    ) {
        return ResponseEntity.status(status)
                .body(new ApiError(code, message, List.of()));
    }
}