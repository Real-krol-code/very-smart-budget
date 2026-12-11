package org.example.budget;

import org.example.auth.domain.Actor;
import org.example.budget.BudgetDtos.*;
import org.example.common.api.ApiError;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

import java.time.DateTimeException;
import java.time.YearMonth;
import java.util.ArrayList;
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
    public List<Category> categories(
            @AuthenticationPrincipal Actor actor
    ) {
        return service.categories(UUID.fromString(actor.userId()));
    }

    @PostMapping("/budgets")
    public ResponseEntity<String> create(
            @AuthenticationPrincipal Actor actor,
            @RequestHeader(
                    value = "Idempotency-Key",
                    required = false
            ) String key,
            @RequestBody JsonNode body
    ) {
        object(body, 3, "");

        JsonNode monthNode = body.get("month");

        if (monthNode == null || !monthNode.isString()) {
            throw invalid("month");
        }

        String month = monthNode.stringValue();

        try {
            if (!month.matches("[0-9]{4}-(0[1-9]|1[0-2])")
                    || YearMonth.parse(month).getYear() < 1) {
                throw invalid("month");
            }
        } catch (DateTimeException exception) {
            throw invalid("month");
        }

        Create request = new Create(
                month,
                integer(body, "plannedIncomeMinor", 1, Long.MAX_VALUE),
                shares(body)
        );

        var result = service.create(
                UUID.fromString(actor.userId()),
                request,
                key,
                body.toString()
        );

        return ResponseEntity.status(result.status())
                .contentType(MediaType.APPLICATION_JSON)
                .body(result.body());
    }

    @GetMapping("/budgets/{budgetId}")
    public Budget get(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID budgetId
    ) {
        return service.get(
                UUID.fromString(actor.userId()),
                budgetId
        );
    }

    @PutMapping("/budgets/{budgetId}")
    public Budget update(
            @AuthenticationPrincipal Actor actor,
            @PathVariable UUID budgetId,
            @RequestBody JsonNode body
    ) {
        object(body, 3, "");

        Update request = new Update(
                integer(body, "version", 1, Long.MAX_VALUE),
                integer(body, "plannedIncomeMinor", 1, Long.MAX_VALUE),
                shares(body)
        );

        return service.update(
                UUID.fromString(actor.userId()),
                budgetId,
                request
        );
    }

    @ExceptionHandler(Problem.class)
    public ResponseEntity<ApiError> problem(Problem exception) {
        return ResponseEntity.status(exception.status)
                .body(new ApiError(
                        exception.status == 400
                                ? "INVALID_REQUEST"
                                : "VALIDATION_FAILED",
                        exception.getMessage(),
                        List.of(new ApiError.FieldViolation(
                                exception.field,
                                exception.reason
                        ))
                ));
    }

    private static List<Share> shares(JsonNode body) {
        JsonNode values = body.get("allocations");

        if (values == null || !values.isArray() || values.isEmpty()) {
            throw invalid("allocations");
        }

        List<Share> result = new ArrayList<>();

        for (JsonNode value : values) {
            object(value, 2, "allocations");

            JsonNode id = value.get("categoryId");

            if (id == null || !id.isString()) {
                throw invalid("allocations.categoryId");
            }

            UUID categoryId;

            try {
                categoryId = UUID.fromString(id.stringValue());

                if (!categoryId.toString().equalsIgnoreCase(id.stringValue())) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException exception) {
                throw invalid("allocations.categoryId");
            }

            result.add(new Share(
                    categoryId,
                    (int) integer(value, "shareBasisPoints", 0, 10000)
            ));
        }

        return List.copyOf(result);
    }

    private static void object(JsonNode value, int size, String field) {
        if (value == null || !value.isObject() || value.size() != size) {
            throw invalid(field);
        }
    }

    private static long integer(
            JsonNode body,
            String field,
            long min,
            long max
    ) {
        JsonNode value = body.get(field);

        if (value == null
                || !value.isIntegralNumber()
                || !value.canConvertToLong()) {
            throw invalid(field);
        }

        long result = value.longValue();

        if (result < min || result > max) {
            throw invalid(field);
        }

        return result;
    }

    private static Problem invalid(String field) {
        return new Problem(
                400,
                field,
                "INVALID_FORMAT",
                "Некорректный формат запроса"
        );
    }
}