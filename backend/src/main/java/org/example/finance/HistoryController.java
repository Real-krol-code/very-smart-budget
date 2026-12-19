package org.example.finance;

import org.example.auth.domain.Actor;
import org.example.common.api.ApiException;
import org.example.common.api.EventCursor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class HistoryController {
    private final HistoryRepository history;
    private final EventCursor cursors;

    public HistoryController(HistoryRepository history, EventCursor cursors) {
        this.history = history;
        this.cursors = cursors;
    }

    @GetMapping("/history")
    public EventCursor.Page<HistoryEvent.Summary> list(@AuthenticationPrincipal Actor actor,
                                          @RequestParam(required = false) String cursor,
                                          @RequestParam(defaultValue = "50") int limit) {
        return page(actor.userId(), null, cursor, limit);
    }

    @GetMapping("/transactions/{transactionId}/history")
    public EventCursor.Page<HistoryEvent.Summary> transactionHistory(
            @AuthenticationPrincipal Actor actor, @PathVariable UUID transactionId,
            @RequestParam(required = false) String cursor, @RequestParam(defaultValue = "50") int limit) {
        UUID user = actor.userId();
        if (!history.hasTransactionOrHistory(user, transactionId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Операция не найдена");
        }
        return page(user, transactionId, cursor, limit);
    }

    private EventCursor.Page<HistoryEvent.Summary> page(UUID user, UUID transaction, String cursor, int limit) {
        String scope = "history/" + user + "/" + transaction;
        var position = cursors.decode(cursor, scope, limit);
        var rows = history.page(user, transaction, position, limit + 1);
        return cursors.page(rows, limit, scope);
    }

    @GetMapping("/history/{eventId}")
    public HistoryEvent detail(@AuthenticationPrincipal Actor actor, @PathVariable UUID eventId) {
        UUID user = actor.userId();
        return history.find(user, eventId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Событие не найдено"));
    }
}
