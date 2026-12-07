package org.example.finance;

import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.ContributionResponse;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.GoalPage;
import org.example.finance.GoalDtos.GoalView;
import org.example.finance.GoalDtos.ValidationErrors;
import org.springframework.http.HttpStatus;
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

    // ЗАГЛУШКА авторизации: заменить на @AuthenticationPrincipal Actor actor из auth-модуля
    private UUID currentUser(String headerUserId) {
        if (headerUserId == null || headerUserId.isBlank())
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "X-User-Id required");
        try {
            return UUID.fromString(headerUserId);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-User-Id must be UUID");
        }
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public GoalView create(@RequestHeader(value = "X-User-Id", required = false) String userId,
                           @RequestBody CreateGoalRequest body) {
        return service.create(currentUser(userId), body);
    }

    @GetMapping
    public GoalPage list(@RequestHeader(value = "X-User-Id", required = false) String userId,
                         @RequestParam(required = false) String status,
                         @RequestParam(required = false) String cursor,
                         @RequestParam(defaultValue = "50") int limit) {
        if (limit < 1 || limit > 200)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be 1..200");
        return service.list(currentUser(userId), status, cursor, limit);
    }

    @GetMapping("/{goalId}")
    public GoalView get(@RequestHeader(value = "X-User-Id", required = false) String userId,
                        @PathVariable UUID goalId) {
        return service.view(currentUser(userId), goalId);
    }

    @PostMapping("/{goalId}/contributions")
    @ResponseStatus(HttpStatus.CREATED)
    public ContributionResponse contribute(@RequestHeader(value = "X-User-Id", required = false) String userId,
                                           @PathVariable UUID goalId,
                                           @RequestBody ContributionRequest body) {
        return service.contribute(currentUser(userId), goalId, body);
    }

    @ExceptionHandler(GoalService.ValidationException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public ValidationErrors onValidation(GoalService.ValidationException e) {
        return new ValidationErrors(e.errors);
    }
}
