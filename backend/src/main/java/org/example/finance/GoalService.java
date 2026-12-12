package org.example.finance;

import org.example.finance.GoalDtos.ContributionRequest;
import org.example.finance.GoalDtos.ContributionResponse;
import org.example.finance.GoalDtos.ContributionView;
import org.example.finance.GoalDtos.CreateGoalRequest;
import org.example.finance.GoalDtos.FieldError;
import org.example.finance.GoalDtos.GoalPage;
import org.example.finance.GoalDtos.GoalView;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class GoalService {

    public static class ValidationException extends RuntimeException {
        public final List<FieldError> errors;

        public ValidationException(List<FieldError> errors) {
            super("validation failed");
            this.errors = errors;
        }
    }

    private record GoalRow(UUID id, String name, String description, BigDecimal targetAmount,
                           String currency, LocalDate targetDate, String status, OffsetDateTime createdAt) {}

    private record GoalWithSaved(GoalRow goal, BigDecimal saved) {}

    private static final Set<String> STATUSES = Set.of("ACTIVE", "COMPLETED", "PAUSED", "CANCELLED");

    private static final String GOAL_SELECT = """
            SELECT id, name, description, target_amount, currency_code, target_date, goal_status, created_at
            FROM savings_goals
            """;

    private final JdbcClient jdbc;

    public GoalService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public GoalView create(UUID userId, CreateGoalRequest r) {
        List<FieldError> errors = new ArrayList<>();
        if (r == null) throw new ValidationException(List.of(new FieldError("body", "required")));
        if (r.name() == null || r.name().isBlank()) errors.add(new FieldError("name", "required"));
        else if (r.name().length() > 150) errors.add(new FieldError("name", "max 150 chars"));
        checkAmount(r.targetAmount(), "targetAmount", errors);
        if (r.targetAmount() != null && r.targetAmount().signum() <= 0)
            errors.add(new FieldError("targetAmount", "must be > 0"));
        if (r.currency() == null || !r.currency().matches("[A-Z]{3}"))
            errors.add(new FieldError("currency", "ISO-4217 alpha-3"));
        if (r.targetDate() == null) errors.add(new FieldError("targetDate", "required"));
        else if (!r.targetDate().isAfter(LocalDate.now(ZoneOffset.UTC)))
            errors.add(new FieldError("targetDate", "must be in the future"));
        if (!errors.isEmpty()) throw new ValidationException(errors);

        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO savings_goals (id, user_id, name, description, target_amount, currency_code, target_date)
                VALUES (:id, :user, :name, :descr, :amount, :cur, :date)
                """)
                .param("id", id).param("user", userId).param("name", r.name().trim())
                .param("descr", r.description()).param("amount", r.targetAmount())
                .param("cur", r.currency()).param("date", r.targetDate())
                .update();
        return progress(find(userId, id), BigDecimal.ZERO);
    }

    public GoalView view(UUID userId, UUID goalId) {
        return progress(find(userId, goalId), saved(goalId));
    }

    public GoalPage list(UUID userId, String status, String cursor, int limit) {
        if (status != null && !STATUSES.contains(status))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "unknown status");

        StringBuilder sql = new StringBuilder("""
                SELECT g.id, g.name, g.description, g.target_amount, g.currency_code, g.target_date,
                       g.goal_status, g.created_at, COALESCE(s.saved, 0) AS saved
                FROM savings_goals g
                LEFT JOIN LATERAL (
                    SELECT SUM(c.amount) AS saved FROM savings_goal_contributions c
                    WHERE c.savings_goal_id = g.id
                ) s ON true
                WHERE g.user_id = :user
                """);
        if (status != null) sql.append(" AND g.goal_status = :status ");

        OffsetDateTime cTs = null;
        UUID cId = null;
        if (cursor != null) {
            String[] p = decode(cursor).split("\\|", 2);
            try {
                cTs = OffsetDateTime.parse(p[0]);
                cId = UUID.fromString(p[1]);
            } catch (RuntimeException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
            }
            sql.append(" AND (g.created_at, g.id) < (:cTs, :cId) ");
        }
        sql.append(" ORDER BY g.created_at DESC, g.id DESC LIMIT :lim ");

        var spec = jdbc.sql(sql.toString()).param("user", userId).param("lim", limit + 1);
        if (status != null) spec = spec.param("status", status);
        if (cTs != null) spec = spec.param("cTs", cTs).param("cId", cId);

        List<GoalWithSaved> rows = spec
                .query((rs, n) -> new GoalWithSaved(mapGoal(rs), rs.getBigDecimal("saved"))).list();
        boolean hasMore = rows.size() > limit;
        List<GoalView> items = (hasMore ? rows.subList(0, limit) : rows).stream()
                .map(r -> progress(r.goal(), r.saved())).toList();
        String next = hasMore ? encode(items.get(items.size() - 1)) : null;
        return new GoalPage(items, next);
    }

    // FOR UPDATE блокирует цель: два параллельных пополнения не пройдут после достижения суммы
    @Transactional
    public ContributionResponse contribute(UUID userId, UUID goalId, ContributionRequest r) {
        List<FieldError> errors = new ArrayList<>();
        if (r == null) throw new ValidationException(List.of(new FieldError("body", "required")));
        checkAmount(r.amount(), "amount", errors);
        if (r.amount() != null && r.amount().signum() <= 0)
            errors.add(new FieldError("amount", "must be > 0"));
        if (!errors.isEmpty()) throw new ValidationException(errors);

        GoalRow g = jdbc.sql(GOAL_SELECT + " WHERE id = :id AND user_id = :user FOR UPDATE ")
                .param("id", goalId).param("user", userId)
                .query((rs, n) -> mapGoal(rs)).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "goal not found"));
        if (!"ACTIVE".equals(g.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "goal is not available for contributions: " + g.status());

        UUID cid = UUID.randomUUID();
        OffsetDateTime contributedAt = jdbc.sql("""
                INSERT INTO savings_goal_contributions (id, savings_goal_id, user_id, amount, note)
                VALUES (:id, :goal, :user, :amount, :note)
                RETURNING contributed_at
                """)
                .param("id", cid).param("goal", goalId).param("user", userId)
                .param("amount", r.amount()).param("note", r.note())
                .query((rs, n) -> rs.getObject(1, OffsetDateTime.class)).single();

        BigDecimal saved = saved(goalId);
        if (saved.compareTo(g.targetAmount()) >= 0) {
            jdbc.sql("""
                    UPDATE savings_goals SET goal_status = 'COMPLETED', updated_at = CURRENT_TIMESTAMP
                    WHERE id = :id
                    """).param("id", goalId).update();
        }
        GoalView view = progress(find(userId, goalId), saved);
        return new ContributionResponse(new ContributionView(cid, r.amount(), r.note(), contributedAt), view);
    }

    private GoalRow find(UUID userId, UUID goalId) {
        return jdbc.sql(GOAL_SELECT + " WHERE id = :id AND user_id = :user ")
                .param("id", goalId).param("user", userId)
                .query((rs, n) -> mapGoal(rs)).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "goal not found"));
    }

    private GoalRow mapGoal(ResultSet rs) throws SQLException {
        return new GoalRow(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getString("description"), rs.getBigDecimal("target_amount"),
                rs.getString("currency_code"), rs.getObject("target_date", LocalDate.class),
                rs.getString("goal_status"), rs.getObject("created_at", OffsetDateTime.class));
    }

    private BigDecimal saved(UUID goalId) {
        return jdbc.sql("""
                SELECT COALESCE(SUM(amount), 0) FROM savings_goal_contributions
                WHERE savings_goal_id = :id
                """).param("id", goalId).query((rs, n) -> rs.getBigDecimal(1)).single();
    }

    private GoalView progress(GoalRow g, BigDecimal saved) {
        BigDecimal target = g.targetAmount();
        BigDecimal remaining = target.subtract(saved).max(BigDecimal.ZERO);
        boolean achieved = saved.compareTo(target) >= 0;
        BigDecimal percent = saved.multiply(BigDecimal.valueOf(100))
                .divide(target, 2, RoundingMode.HALF_UP).min(BigDecimal.valueOf(100));

        Long daysLeft = null;
        Integer monthsLeft = null;
        BigDecimal recommended = achieved ? BigDecimal.ZERO.setScale(2) : null;
        boolean overdue = false;

        if (g.targetDate() != null) {
            long days = ChronoUnit.DAYS.between(LocalDate.now(ZoneOffset.UTC), g.targetDate());
            daysLeft = days;
            overdue = days < 0 && !achieved;
            monthsLeft = (int) Math.max(1, Math.ceil(days / 30.0));
            if (!achieved) recommended = remaining.divide(BigDecimal.valueOf(monthsLeft), 2, RoundingMode.UP);
        }
        return new GoalView(g.id(), g.name(), g.description(), target, g.currency(), g.targetDate(),
                g.status(), g.createdAt(), saved, remaining, percent, daysLeft, monthsLeft,
                recommended, achieved, overdue);
    }

    private void checkAmount(BigDecimal a, String field, List<FieldError> errors) {
        if (a == null) {
            errors.add(new FieldError(field, "required"));
            return;
        }
        var s = a.stripTrailingZeros();
        if (s.scale() > 4 || s.precision() - s.scale() > 15)
            errors.add(new FieldError(field, "must fit NUMERIC(19,4)"));
    }

    private String encode(GoalView g) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (g.createdAt() + "|" + g.id()).getBytes(StandardCharsets.UTF_8));
    }

    private String decode(String s) {
        try {
            return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor");
        }
    }
}
