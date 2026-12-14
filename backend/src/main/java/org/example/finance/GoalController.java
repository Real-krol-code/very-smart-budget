package org.example.finance;

import org.example.auth.domain.Actor;
import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.ContributionResponse;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.GoalPage;
import org.example.finance.GoalDtos.GoalView;
import org.example.finance.GoalDtos.ValidationErrors;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

@RestController
@RequestMapping("/v1/goals")
public class GoalController {

    private final GoalService service;

    public GoalController(GoalService service) {
        this.service = service;
    }

    private UUID userId(Actor actor) {
        return actor.userId();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GoalView create(@AuthenticationPrincipal Actor actor,
                           @RequestBody CreateGoalRequest body) {
        return service.create(userId(actor), body);
    }

    @GetMapping
    public GoalPage list(@AuthenticationPrincipal Actor actor,
                         @RequestParam(required = false) String status,
                         @RequestParam(required = false) String cursor,
                         @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be 1..200");
        return service.list(userId(actor), status, cursor, limit);
    }

    @GetMapping("/{goalId}")
    public GoalView get(@AuthenticationPrincipal Actor actor,
                        @PathVariable UUID goalId) {
        return service.view(userId(actor), goalId);
    }

    @PostMapping("/{goalId}/contributions")
    public ResponseEntity<ContributionResponse> contribute(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID goalId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody ContributionRequest body) {

        if (idempotencyKey == null || idempotencyKey.isBlank())
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Idempotency-Key required");

        var out = service.contribute(userId(actor), goalId, idempotencyKey, body);
        return ResponseEntity.status(out.replayed() ? HttpStatus.OK : HttpStatus.CREATED)
                .body(out.response());
    }

    @ExceptionHandler(GoalService.ValidationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ValidationErrors onValidation(GoalService.ValidationException e) {
        return new ValidationErrors(e.errors);
    }
}