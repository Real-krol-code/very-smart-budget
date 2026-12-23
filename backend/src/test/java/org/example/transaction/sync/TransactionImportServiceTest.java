package org.example.transaction.sync;

import io.qameta.allure.Epic;
import io.qameta.allure.Feature;
import io.qameta.allure.Severity;
import io.qameta.allure.SeverityLevel;
import io.qameta.allure.Story;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.example.transaction.CategoryAssignmentService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@Epic("Банковские операции")
@Feature("Импорт операций")
class TransactionImportServiceTest {

    @Test
    @Story("Импорт операций")
    @DisplayName("Импорт отклоняется, если external_user_id подключения состоит из пробелов")
    @Severity(SeverityLevel.NORMAL)
    void rejectsBlankExternalUserId() {
        TransactionImportRepository repository = mock(TransactionImportRepository.class);
        CategoryAssignmentService assignment = mock(CategoryAssignmentService.class);
        PlatformTransactionManager transactionManager =
                mock(PlatformTransactionManager.class);
        TransactionStatus status = mock(TransactionStatus.class);
        when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(status);
        UUID userId = UUID.randomUUID();
        UUID connectionId = UUID.randomUUID();
        when(repository.lockConnection(userId, connectionId))
                .thenReturn(Optional.of(
                        new TransactionImportRepository.BankIdentity("SAME_BANK", "   ")
                ));
        TransactionImportService service = new TransactionImportService(
                repository,
                assignment,
                transactionManager
        );
        BankTransactionDto operation = new BankTransactionDto(
                "external-id",
                new BigDecimal("10.00"),
                "RUB",
                "EXPENSE",
                "Shop",
                "5411",
                "description",
                OffsetDateTime.of(2026, 11, 15, 10, 0, 0, 0, ZoneOffset.UTC),
                "POSTED"
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> service.importOne(userId, connectionId, operation)
        );

        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, exception.getStatusCode());
        verifyNoInteractions(assignment);
    }
}
