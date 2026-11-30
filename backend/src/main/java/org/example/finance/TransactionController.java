package org.example.finance;

import org.example.finance.TransactionDtos.CategoryAssignment;
import org.example.finance.TransactionDtos.TransactionPage;
import org.example.finance.TransactionDtos.TransactionView;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.UUID;

@RestController
@RequestMapping("/v1/transactions")
public class TransactionController {

    private final TransactionQueryService service;
    public TransactionController(TransactionQueryService service) { this.service = service; }

    // заменить на @AuthenticationPrincipal Actor actor, когда auth будет
    private UUID currentUser(String headerUserId) {
        if (headerUserId == null || headerUserId.isBlank())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "X-User-Id required");
        try { return UUID.fromString(headerUserId); }
        catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-User-Id must be UUID");
        }
    }

    @GetMapping
    public TransactionPage list(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestParam String month,
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "50") int limit,
            @RequestParam(required = false) UUID categoryId,
            @RequestParam(required = false) String type) {
        YearMonth ym;
        try { ym = YearMonth.parse(month); }
        catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "month must be YYYY-MM");
        }
        if (limit < 1 || limit > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be 1..200");
        return service.list(currentUser(userId), ym, cursor, limit, categoryId, type);
    }

    @GetMapping("/{transactionId}")
    public TransactionView get(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @PathVariable UUID transactionId) {
        return service.get(currentUser(userId), transactionId);
    }

    @PutMapping("/{transactionId}/category")
    public TransactionView assignCategory(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @PathVariable UUID transactionId,
            @RequestBody CategoryAssignment body) {
        if (body == null || body.categoryId() == null)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "categoryId required");
        return service.assignCategory(currentUser(userId), transactionId, body.categoryId(), body.reason());
    }
}
