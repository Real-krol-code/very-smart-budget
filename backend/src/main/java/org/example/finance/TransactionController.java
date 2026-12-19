package org.example.finance;

import jakarta.validation.Valid;
import org.example.auth.domain.Actor;
import org.example.budget.SpendingService;
import org.example.finance.TransactionDtos.CategoryChange;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/v1/transactions")
public class TransactionController {

    private final TransactionQueryService service;
    private final CategoryAssignmentService assignment;
    private final SpendingService spending;

    public TransactionController(TransactionQueryService service, CategoryAssignmentService assignment,
                                 SpendingService spending) {
        this.service = service;
        this.assignment = assignment;
        this.spending = spending;
    }

    @GetMapping
    public TransactionPage list(
            @AuthenticationPrincipal Actor actor,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String type
    ) {
        YearMonth period;

        if (month == null) {
            period = spending.currentMonth();
        } else {
            try {
                period = YearMonth.parse(month);
            } catch (DateTimeParseException exception) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "month must be YYYY-MM"
                );
            }
        }

        if (limit < 1 || limit > 200) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "limit must be 1..200"
            );
        }

        return service.list(
                actor.userId(),
                period,
                cursor,
                limit,
                categoryId,
                type
        );
    }

    @GetMapping("/{transactionId}")
    public TransactionView get(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID transactionId
    ) {
        return service.get(
                actor.userId(),
                transactionId
        );
    }

    @PutMapping("/{transactionId}/category")
    public CategoryChange assignCategory(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID transactionId,
            @Valid @RequestBody ChangeCategoryRequest request
    ) {
        return assignment.manual(actor.userId(), transactionId, request.categoryId(), request.version());
    }
}
