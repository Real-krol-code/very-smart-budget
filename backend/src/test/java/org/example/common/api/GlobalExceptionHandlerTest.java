package org.example.common.api;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.auth.application.InvalidCredentialsException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.InvalidDataAccessApiUsageException;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Epic("Общие компоненты")
@Feature("Обработка исключений API")
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    @Story("Обработка исключений API")
    @DisplayName("Недействительные учётные данные возвращают 401 с WWW-Authenticate")
    @Severity(SeverityLevel.NORMAL)
    void invalidCredentialsReturnsUnauthorized() {
        ResponseEntity<ApiError> response = handler.handleInvalidCredentials();

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
        assertEquals("Bearer", response.getHeaders().getFirst(HttpHeaders.WWW_AUTHENTICATE));
        assertNotNull(response.getBody());
        assertEquals("UNAUTHORIZED", response.getBody().code());
        assertEquals(List.of(), response.getBody().details());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("Ошибка без SQLException в цепочке причин возвращает 500")
    @Severity(SeverityLevel.NORMAL)
    void databaseErrorWithoutSqlCauseReturnsInternalError() {
        ResponseEntity<ApiError> response = handler.handleDatabaseException(
                new InvalidDataAccessApiUsageException("no sql cause")
        );

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("INTERNAL_ERROR", response.getBody().code());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState P0404 преобразуется в 404")
    @Severity(SeverityLevel.NORMAL)
    void sqlStateP0404ReturnsNotFound() {
        ResponseEntity<ApiError> response = databaseError("P0404", "TRANSACTION_NOT_FOUND");

        assertEquals(HttpStatus.NOT_FOUND, response.getStatusCode());
        assertEquals("NOT_FOUND", response.getBody().code());
        assertEquals("Объект не найден", response.getBody().message());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState P0409 преобразуется в 409 VERSION_CONFLICT")
    @Severity(SeverityLevel.NORMAL)
    void sqlStateP0409ReturnsVersionConflict() {
        ResponseEntity<ApiError> response = databaseError("P0409", "VERSION_CONFLICT");

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("VERSION_CONFLICT", response.getBody().code());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState 23505 преобразуется в 409 CONFLICT")
    @Severity(SeverityLevel.NORMAL)
    void sqlState23505ReturnsConflict() {
        ResponseEntity<ApiError> response = databaseError("23505", "duplicate key");

        assertEquals(HttpStatus.CONFLICT, response.getStatusCode());
        assertEquals("CONFLICT", response.getBody().code());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState P0422 с известной причиной возвращает 422 и причину из сообщения")
    @Severity(SeverityLevel.CRITICAL)
    void sqlStateP0422ReturnsBusinessRuleViolationForKnownReason() {
        for (String reason : List.of(
                "CATEGORY_UNAVAILABLE",
                "BANK_OPERATION_IDENTITY_IMMUTABLE",
                "OWNER_CHANGE_NOT_ALLOWED"
        )) {
            ResponseEntity<ApiError> response = databaseError(
                    "P0422",
                    "prefix " + reason + " suffix"
            );

            assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, response.getStatusCode());
            assertNotNull(response.getBody());
            assertEquals("BUSINESS_RULE_VIOLATION", response.getBody().code());
            assertEquals(reason, response.getBody().details().getFirst().reason());
        }
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState P0422 с неизвестным или отсутствующим сообщением возвращает OPERATION_NOT_ALLOWED")
    @Severity(SeverityLevel.CRITICAL)
    void sqlStateP0422FallsBackToGenericReason() {
        ResponseEntity<ApiError> unknownReason = databaseError("P0422", "SOMETHING_ELSE");
        assertEquals(
                "OPERATION_NOT_ALLOWED",
                unknownReason.getBody().details().getFirst().reason()
        );

        ResponseEntity<ApiError> missingMessage = handler.handleDatabaseException(
                new InvalidDataAccessApiUsageException(
                        "db failure",
                        new SQLException(null, "P0422")
                )
        );
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, missingMessage.getStatusCode());
        assertEquals(
                "OPERATION_NOT_ALLOWED",
                missingMessage.getBody().details().getFirst().reason()
        );
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("DataAccessResourceFailureException преобразуется в 503")
    @Severity(SeverityLevel.NORMAL)
    void resourceFailureExceptionReturnsServiceUnavailable() {
        ResponseEntity<ApiError> response = handler.handleDatabaseException(
                new DataAccessResourceFailureException("database down")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("SERVICE_UNAVAILABLE", response.getBody().code());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("TransientDataAccessResourceException преобразуется в 503")
    @Severity(SeverityLevel.NORMAL)
    void transientResourceExceptionReturnsServiceUnavailable() {
        ResponseEntity<ApiError> response = handler.handleDatabaseException(
                new TransientDataAccessResourceException("temporary failure")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("SERVICE_UNAVAILABLE", response.getBody().code());
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("SQLState недоступности базы (08, 53, 57P01..57P03) преобразуется в 503")
    @Severity(SeverityLevel.NORMAL)
    void unavailableSqlStatesReturnServiceUnavailable() {
        for (String state : List.of("08006", "53300", "57P01", "57P02", "57P03")) {
            ResponseEntity<ApiError> response = databaseError(state, "unavailable");

            assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode(), state);
            assertEquals("SERVICE_UNAVAILABLE", response.getBody().code(), state);
        }
    }

    @Test
    @Story("Обработка исключений API")
    @DisplayName("Неизвестный SQLState возвращает 500, но находит вложенный SQLException")
    @Severity(SeverityLevel.NORMAL)
    void unknownSqlStateReturnsInternalErrorAndFindsNestedSqlException() {
        SQLException nested = new SQLException("nested", "99999");
        ResponseEntity<ApiError> response = handler.handleDatabaseException(
                new InvalidDataAccessApiUsageException(
                        "outer",
                        new IllegalStateException("middle", nested)
                )
        );

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, response.getStatusCode());
        assertEquals("INTERNAL_ERROR", response.getBody().code());
        assertTrue(response.getBody().details().isEmpty());
    }

    private ResponseEntity<ApiError> databaseError(String sqlState, String message) {
        return handler.handleDatabaseException(
                new InvalidDataAccessApiUsageException(
                        "db failure",
                        new SQLException(message, sqlState)
                )
        );
    }
}
