package org.example.transaction.api;

import jakarta.validation.Valid;
import org.example.auth.domain.Actor;
import org.example.budget.spending.SpendingService;
import org.example.common.api.ApiException;
import org.example.transaction.CategoryAssignmentService;
import org.example.transaction.TransactionQueryService;
import org.example.transaction.api.TransactionDtos.CategoryChange;
import org.example.transaction.api.TransactionDtos.Operation;
import org.example.transaction.api.TransactionDtos.TransactionPage;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.bind.annotation.ResponseStatus;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/v1/transactions")
public class TransactionController {

    private final TransactionQueryService service;
    private final ManualTransactionService manual;
    private final CategoryAssignmentService assignment;
    private final SpendingService spending;

    public TransactionController(TransactionQueryService service, CategoryAssignmentService assignment,
                                 SpendingService spending, ManualTransactionService manual) {
        this.service = service;
        this.manual = manual;
        this.assignment = assignment;
        this.spending = spending;
    }

    @GetMapping
    public TransactionPage list(
            @AuthenticationPrincipal Actor actor,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit) {
        YearMonth period;
        if (month == null) {
            period = spending.currentMonth();
        } else {
            try {
                period = YearMonth.parse(month);
            } catch (DateTimeParseException e) {
                throw ApiException.invalid("month", "INVALID_MONTH", "month должен быть YYYY-MM");
            }
        }
        return service.list(actor.userId(), period, cursor, limit);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Operation create(
            @AuthenticationPrincipal Actor actor,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody CreateTransactionRequest request
    ) {
        return Operation.from(manual.create(actor.userId(), key, request));
    }

    @GetMapping("/{transactionId}")
    public Operation get(@AuthenticationPrincipal Actor actor, @PathVariable UUID transactionId) {
        return Operation.from(service.get(actor.userId(), transactionId));
    }

    @PutMapping("/{transactionId}/category")
    public CategoryChange assignCategory(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID transactionId,
            @Valid @RequestBody ChangeCategoryRequest request) {
        return assignment.manual(actor.userId(), transactionId, request.categoryId(), request.version());
    }
}
