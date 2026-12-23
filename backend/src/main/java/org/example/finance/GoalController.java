package org.example.finance;

import org.example.auth.domain.Actor;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.ContributionResult;
import org.example.finance.GoalDtos.GoalCreate;
import org.example.finance.GoalDtos.GoalView;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/v1/goals")
public class GoalController {

    private final GoalService service;

    public GoalController(GoalService service) { this.service = service; }

    @GetMapping
    public List<GoalView> list(@AuthenticationPrincipal Actor actor) {
        return service.list(actor.userId());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GoalView create(@AuthenticationPrincipal Actor actor,
                           @RequestHeader("Idempotency-Key") String key,
                           @RequestBody GoalCreate body) {
        return service.create(actor.userId(), body, key);
    }

    @GetMapping("/{goalId}")
    public GoalView get(@AuthenticationPrincipal Actor actor, @PathVariable UUID goalId) {
        return service.view(actor.userId(), goalId);
    }

    @PostMapping("/{goalId}/contributions")
    @ResponseStatus(HttpStatus.CREATED)
    public ContributionResult contribute(@AuthenticationPrincipal Actor actor,
                                         @PathVariable UUID goalId,
                                         @RequestHeader("Idempotency-Key") String key,
                                         @RequestBody ContributionCreate body) {
        return service.contribute(actor.userId(), goalId, key, body);
    }
}
