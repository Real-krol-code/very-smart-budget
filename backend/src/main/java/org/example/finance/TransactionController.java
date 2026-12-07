package org.example.finance;

import org.example.auth.domain.Actor;
import org.example.finance.TransactionDtos.CategoryAssignment;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/v1/transactions")
public class TransactionController {

    private final TransactionQueryService service;

    public TransactionController(TransactionQueryService service) {
        this.service = service;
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
            period = YearMonth.now(ZoneOffset.UTC);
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
                UUID.fromString(actor.userId()),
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
                UUID.fromString(actor.userId()),
                transactionId
        );
    }

    @PutMapping("/{transactionId}/category")
    public TransactionView assignCategory(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID transactionId,
            @RequestBody CategoryAssignment body
    ) {
        if (body == null
                || body.categoryId() == null
                || body.version() == null
                || body.version() < 0) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "categoryId and non-negative version are required"
            );
        }

        return service.assignCategory(
                UUID.fromString(actor.userId()),
                transactionId,
                body.categoryId(),
                body.reason(),
                body.version()
        );
    }
}