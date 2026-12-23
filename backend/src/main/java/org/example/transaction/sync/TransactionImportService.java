package org.example.transaction.sync;

import org.example.budget.OperationClassifier;
import org.example.integration.bank.BankDtos.BankTransactionDto;
import org.example.transaction.CategoryAssignmentService;
import org.example.transaction.sync.TransactionImportRepository.BankIdentity;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@Service
public class TransactionImportService {
    public enum Outcome {
        INSERTED,
        CLASSIFICATION_FAILED,
        UNCHANGED,
        CHANGED_DUPLICATE
    }

    private static final Logger log = LoggerFactory.getLogger(TransactionImportService.class);
    private static final long INITIAL_VERSION = 1;
    private final CategoryAssignmentService assignment;
    private final TransactionImportRepository repository;
    private final TransactionTemplate transaction;

    public TransactionImportService(TransactionImportRepository repository, CategoryAssignmentService assignment,
                                    PlatformTransactionManager manager) {
        this.transaction = new TransactionTemplate(manager);
        this.transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.repository = repository;
        this.assignment = assignment;
    }

    public BankIdentity connectionIdentity(UUID userId, UUID connectionId) {
        return repository.lockConnection(userId, connectionId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "active bank connection not found"));
    }

    public Outcome importOne(UUID userId, UUID connectionId, BankTransactionDto operation) {
        return importOne(userId, connectionId, connectionIdentity(userId, connectionId), operation);
    }

    public Outcome importOne(UUID userId, UUID connectionId, BankIdentity identity, BankTransactionDto operation) {
        UUID transactionId = UUID.randomUUID();
        Outcome outcome = transaction.execute(status -> save(userId, connectionId, transactionId, operation, identity));
        return classify(userId, transactionId, outcome);
    }

    private Outcome classify(UUID userId, UUID transactionId, Outcome outcome) {
        if (outcome != Outcome.INSERTED) {
            return outcome;
        }
        try {
            var result = assignment.automatic(userId, transactionId, INITIAL_VERSION);
            if (result == OperationClassifier.Status.CATEGORY_UNAVAILABLE) {
                return Outcome.CLASSIFICATION_FAILED;
            }
        } catch (RuntimeException ex) {
            log.warn("Не удалось назначить категорию операции {}", transactionId, ex);
            return Outcome.CLASSIFICATION_FAILED;
        }
        return Outcome.INSERTED;
    }

    private Outcome save(UUID user, UUID connection, UUID transactionId,
                         BankTransactionDto operation, BankIdentity identity) {
        if (identity.externalUserId() == null || identity.externalUserId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT,
                    "external_user_id is required for bank import");
        }
        if (!repository.reserve(transactionId, user, identity, operation)) {
            var existing = repository.findExisting(identity, operation);
            if (!existing.userId().equals(user)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "bank operation belongs to another user");
            }
            return existing.unchanged() ? Outcome.UNCHANGED : Outcome.CHANGED_DUPLICATE;
        }
        repository.insert(user, connection, transactionId, operation, INITIAL_VERSION);
        return Outcome.INSERTED;
    }
}
