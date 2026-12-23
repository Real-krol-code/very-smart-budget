package org.example.budget.api;

import jakarta.validation.Valid;
import org.example.auth.domain.Actor;
import org.example.budget.BudgetService;
import org.example.budget.domain.Budget;
import org.example.budget.domain.Category;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1")
public class BudgetController {
    private final BudgetService service;

    public BudgetController(BudgetService service) {
        this.service = service;
    }

    @GetMapping("/categories")
    public List<Category> categories(@AuthenticationPrincipal Actor actor) {
        return service.categories(actor.userId());
    }

    @PostMapping("/budgets")
    @ResponseStatus(HttpStatus.CREATED)
    public Budget create(@AuthenticationPrincipal Actor actor,
                         @RequestHeader(value = "Idempotency-Key", required = false) String key,
                         @Valid @RequestBody CreateBudgetRequest request) {
        return service.create(actor.userId(), request, key);
    }

    @GetMapping("/budgets/{budgetId}")
    public Budget get(@AuthenticationPrincipal Actor actor, @PathVariable UUID budgetId) {
        return service.get(actor.userId(), budgetId);
    }

    @PutMapping("/budgets/{budgetId}")
    public Budget update(@AuthenticationPrincipal Actor actor, @PathVariable UUID budgetId,
                         @Valid @RequestBody UpdateBudgetRequest request) {
        return service.update(actor.userId(), budgetId, request);
    }
}
