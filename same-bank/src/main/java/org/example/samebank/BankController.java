package org.example.samebank;

import jakarta.servlet.http.HttpServletRequest;
import org.example.samebank.BankModels.BankTransaction;
import org.example.samebank.BankModels.Page;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;

@RestController
class BankController {
    record FaultRequest(String mode, Long delayMillis, Integer count, String externalUserId) {}

    private final BankStore store;
    BankController(BankStore store) { this.store = store; }

    @GetMapping("/v1/clients/{clientId}/users/{externalUserId}/transactions")
    Page transactions(@PathVariable String clientId,
                      @PathVariable String externalUserId,
                      @RequestParam(required = false) String month,
                      @RequestParam(required = false) String cursor,
                      @RequestParam(defaultValue = "50") int limit) {
        if (month == null || month.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "month is required (YYYY-MM)");
        YearMonth ym;
        try { ym = YearMonth.parse(month); }
        catch (DateTimeParseException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "month must be YYYY-MM");
        }
        if (limit < 1 || limit > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be 1..200");

        var fault = store.consumeFault(externalUserId);
        if (fault != null) {
            if ("HTTP_500".equals(fault.mode())) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "injected Same Bank failure");
            }
            if ("DELAY".equals(fault.mode())) {
                try {
                    Thread.sleep(fault.delayMillis());
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                            "injected delay interrupted");
                }
            }
        }

        String scoped = clientId + ":" + externalUserId;
        String key = store.hasUser(scoped) ? scoped : (store.hasUser(externalUserId) ? externalUserId : null);
        if (key == null)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "unknown externalUserId");
        try { return store.page(key, ym, cursor, limit); }
        catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
        }
    }

    @PostMapping("/test/clients/{clientId}/users/{externalUserId}/transactions")
    void upsert(@PathVariable String clientId, @PathVariable String externalUserId, @RequestBody BankTransaction t) {
        String scoped = clientId + ":" + externalUserId;
        store.seedScopedUser(scoped, externalUserId);
        store.upsert(scoped, t);
    }

    /** QA-only управление сбоями (HTTP 500 / задержка). Защищён X-Service-Token. */
    @PostMapping("/test/faults")
    void setFault(@RequestBody FaultRequest request) {
        if (request == null || request.mode() == null
                || !("HTTP_500".equals(request.mode()) || "DELAY".equals(request.mode()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "mode must be HTTP_500 or DELAY");
        }
        store.setFault(request.mode(), request.delayMillis() == null ? 0L : request.delayMillis(),
                request.count() == null ? 1 : request.count(), request.externalUserId());
    }

    @DeleteMapping("/test/faults")
    void clearFaults() {
        store.clearFaults();
    }
}
