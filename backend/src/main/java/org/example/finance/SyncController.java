package org.example.finance;

import org.example.auth.domain.Actor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/v1/sync")
public class SyncController {

    private final TransactionSyncService sync;

    public SyncController(TransactionSyncService sync) {
        this.sync = sync;
    }

    @PostMapping("/bank-connections/{connectionId}")
    public ResponseEntity<?> run(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID connectionId,
            @RequestParam String month
    ) {
        YearMonth period;

        try {
            period = YearMonth.parse(month);
        } catch (DateTimeParseException exception) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "month must be YYYY-MM"
            );
        }

        return sync.syncManual(
                        UUID.fromString(actor.userId()),
                        connectionId,
                        period
                )
                .<ResponseEntity<?>>map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of(
                                "error",
                                "sync already running for this connection and month"
                        )));
    }
}