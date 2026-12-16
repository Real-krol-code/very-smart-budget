package org.example.finance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.finance.GoalDtos.*;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class GoalService {

    public static class ValidationException extends RuntimeException {
        public final List<FieldError> errors;
        public ValidationException(List<FieldError> e) { super("validation failed"); this.errors = e; }
    }

    private record GoalRow(UUID id, String name, String description, BigDecimal targetAmount,
                           String currency, LocalDate targetDate, String status,
                           OffsetDateTime createdAt, BigDecimal savedAmount) {}
    private record Idem(String hash, int status, String body) {}

    private static final String OP = "goal.contribution";
    private static final String GOAL_SELECT = """
            SELECT id, name, description, target_amount, currency_code, target_date,
                   goal_status, created_at, saved_amount
            FROM savings_goals
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();

    public GoalService(JdbcClient jdbc, PlatformTransactionManager tm) {
        this.jdbc = jdbc; this.tx = new TransactionTemplate(tm);
    }

    @Transactional
    public GoalView create(UUID userId, CreateGoalRequest r) {
        List<FieldError> e = new ArrayList<>();
        if (r == null) throw new ValidationException(List.of(new FieldError("body", "required")));
        if (r.name() == null || r.name().isBlank()) e.add(new FieldError("name", "required"));
        else if (r.name().length() > 150) e.add(new FieldError("name", "max 150"));
        checkAmount(r.targetAmount(), "targetAmount", e);
        if (r.targetAmount() != null && r.targetAmount().signum() <= 0) e.add(new FieldError("targetAmount", "> 0"));
        if (r.currency() == null || !r.currency().matches("[A-Z]{3}")) e.add(new FieldError("currency", "ISO-3"));
        if (r.targetDate() == null) e.add(new FieldError("targetDate", "required"));
        else if (!r.targetDate().isAfter(LocalDate.now(ZoneOffset.UTC))) e.add(new FieldError("targetDate", "future"));
        if (!e.isEmpty()) throw new ValidationException(e);

        UUID id = UUID.randomUUID();
        OffsetDateTime createdAt = jdbc.sql("""
            INSERT INTO savings_goals (id,user_id,name,description,target_amount,currency_code,target_date,saved_amount)
            VALUES (:id,:u,:n,:d,:a,:c,:t,0)
            RETURNING created_at
            """).param("id", id).param("u", userId).param("n", r.name().trim()).param("d", r.description())
                .param("a", r.targetAmount()).param("c", r.currency()).param("t", r.targetDate())
                .query((rs, n) -> rs.getObject(1, OffsetDateTime.class)).single();

        return progress(new GoalRow(id, r.name().trim(), r.description(), r.targetAmount(),
                r.currency(), r.targetDate(), "ACTIVE", createdAt, BigDecimal.ZERO));
    }

    @Transactional(readOnly = true)
    public GoalView view(UUID userId, UUID goalId) { return progress(find(userId, goalId)); }

    @Transactional(readOnly = true)
    public GoalPage list(UUID userId, String status, String cursor, int limit) {
        StringBuilder sql = new StringBuilder(GOAL_SELECT).append(" WHERE user_id = :u ");
        if (status != null) sql.append(" AND goal_status = :s ");
        OffsetDateTime cTs = null; UUID cId = null;
        if (cursor != null) {
            String[] p = decode(cursor).split("\\|", 2);
            try { cTs = OffsetDateTime.parse(p[0]); cId = UUID.fromString(p[1]); }
            catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor"); }
            sql.append(" AND (created_at, id) < (:ct, :ci) ");
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT :l ");
        var spec = jdbc.sql(sql.toString()).param("u", userId).param("l", limit + 1);
        if (status != null) spec = spec.param("s", status);
        if (cTs != null) spec = spec.param("ct", cTs).param("ci", cId);
        List<GoalRow> rows = spec.query((rs, n) -> map(rs)).list();
        boolean more = rows.size() > limit;
        List<GoalView> items = (more ? rows.subList(0, limit) : rows).stream().map(this::progress).toList();
        return new GoalPage(items, more ? encode(items.get(items.size() - 1)) : null);
    }

    public ContributionOutcome contribute(UUID userId, UUID goalId, String key, ContributionRequest r) {
        List<FieldError> e = new ArrayList<>();
        if (r == null) throw new ValidationException(List.of(new FieldError("body", "required")));
        checkAmount(r.amount(), "amount", e);
        if (r.amount() != null && r.amount().signum() <= 0) e.add(new FieldError("amount", "> 0"));
        if (!e.isEmpty()) throw new ValidationException(e);
        String hash = hash(goalId, r.amount(), r.note());

        Optional<Idem> ex = findIdem(userId, goalId, key);
        if (ex.isPresent()) return replay(ex.get(), hash);
        try {
            return tx.execute(s -> doContribute(userId, goalId, key, r, hash));
        } catch (DataIntegrityViolationException race) {
            return replay(findIdem(userId, goalId, key).orElseThrow(() -> race), hash);
        }
    }

    private ContributionOutcome doContribute(UUID userId, UUID goalId, String key, ContributionRequest r, String hash) {
        GoalRow g = jdbc.sql(GOAL_SELECT + " WHERE id=:id AND user_id=:u FOR UPDATE ")
                .param("id", goalId).param("u", userId).query((rs, n) -> map(rs)).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "goal not found"));
        if (!"ACTIVE".equals(g.status()))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "goal not active: " + g.status());
        BigDecimal remaining = g.targetAmount().subtract(g.savedAmount());
        if (r.amount().compareTo(remaining) > 0)
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "exceeds remaining " + remaining);

        UUID cid = UUID.randomUUID();
        OffsetDateTime at = jdbc.sql("""
                INSERT INTO savings_goal_contributions (id,savings_goal_id,user_id,amount,note)
                VALUES (:id,:g,:u,:a,:n) RETURNING contributed_at
                """).param("id", cid).param("g", goalId).param("u", userId).param("a", r.amount()).param("n", r.note())
                .query((rs, n) -> rs.getObject(1, OffsetDateTime.class)).single();

        BigDecimal newSaved = g.savedAmount().add(r.amount());
        String newStatus = newSaved.compareTo(g.targetAmount()) >= 0 ? "COMPLETED" : "ACTIVE";
        jdbc.sql("UPDATE savings_goals SET saved_amount=:s, goal_status=:st, updated_at=CURRENT_TIMESTAMP WHERE id=:id")
                .param("s", newSaved).param("st", newStatus).param("id", goalId).update();

        GoalRow updated = new GoalRow(g.id(), g.name(), g.description(), g.targetAmount(),
                g.currency(), g.targetDate(), newStatus, g.createdAt(), newSaved);
        ContributionResponse resp = new ContributionResponse(
                new ContributionView(cid, r.amount(), r.note(), at), progress(updated));
        jdbc.sql("""
                INSERT INTO idempotency_records
                    (user_id,operation,resource_id,idempotency_key,request_hash,response_status,response_body,expires_at)
                VALUES (:u,:op,:rid,:key,:h,201,CAST(:b AS jsonb),CURRENT_TIMESTAMP + INTERVAL '24 hours')
                """).param("u", userId).param("op", OP).param("rid", goalId.toString()).param("key", key)
                .param("h", hash).param("b", writeJson(resp)).update();
        return new ContributionOutcome(resp, false);
    }

    private ContributionOutcome replay(Idem ex, String hash) {
        if (!ex.hash().equals(hash))
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Idempotency-Key reused with different body");
        try {
            ContributionResponse resp = om.readValue(ex.body(), ContributionResponse.class);
            return new ContributionOutcome(resp, true);
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private Optional<Idem> findIdem(UUID userId, UUID goalId, String key) {
        return jdbc.sql("""
                SELECT request_hash, response_status, response_body::text AS body
                FROM idempotency_records
                WHERE user_id=:u AND operation=:op AND resource_id=:rid AND idempotency_key=:key
                  AND expires_at > CURRENT_TIMESTAMP
                """).param("u", userId).param("op", OP).param("rid", goalId.toString()).param("key", key)
                .query((rs, n) -> new Idem(rs.getString("request_hash"), rs.getInt("response_status"), rs.getString("body")))
                .optional();
    }

    private GoalRow find(UUID u, UUID id) {
        return jdbc.sql(GOAL_SELECT + " WHERE id=:id AND user_id=:u ").param("id", id).param("u", u)
                .query((rs, n) -> map(rs)).optional()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "goal not found"));
    }

    private GoalRow map(ResultSet rs) throws SQLException {
        return new GoalRow(rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("description"),
                rs.getBigDecimal("target_amount"), rs.getString("currency_code"), rs.getObject("target_date", LocalDate.class),
                rs.getString("goal_status"), rs.getObject("created_at", OffsetDateTime.class), rs.getBigDecimal("saved_amount"));
    }

    private GoalView progress(GoalRow g) {
        BigDecimal saved = g.savedAmount(), target = g.targetAmount();
        BigDecimal remaining = target.subtract(saved).max(BigDecimal.ZERO);
        boolean achieved = saved.compareTo(target) >= 0;
        BigDecimal percent = saved.multiply(BigDecimal.valueOf(100)).divide(target, 2, RoundingMode.HALF_UP).min(BigDecimal.valueOf(100));
        Long daysLeft = null; Integer monthsLeft = null;
        BigDecimal rec = achieved ? BigDecimal.ZERO.setScale(2) : null;
        boolean overdue = false;
        if (g.targetDate() != null) {
            long days = ChronoUnit.DAYS.between(LocalDate.now(ZoneOffset.UTC), g.targetDate());
            daysLeft = days; overdue = days < 0 && !achieved;
            monthsLeft = (int) Math.max(1, Math.ceil(days / 30.0));
            if (!achieved) rec = remaining.divide(BigDecimal.valueOf(monthsLeft), 2, RoundingMode.UP);
        }
        return new GoalView(g.id(), g.name(), g.description(), target, g.currency(), g.targetDate(), g.status(),
                g.createdAt(), saved, remaining, percent, daysLeft, monthsLeft, rec, achieved, overdue);
    }

    private void checkAmount(BigDecimal a, String f, List<FieldError> e) {
        if (a == null) { e.add(new FieldError(f, "required")); return; }
        var s = a.stripTrailingZeros();
        if (s.scale() > 4 || s.precision() - s.scale() > 15) e.add(new FieldError(f, "NUMERIC(19,4)"));
    }
    private String hash(UUID g, BigDecimal a, String note) {
        String c = g + "|" + a.stripTrailingZeros().toPlainString() + "|" + (note == null ? "" : note);
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(c.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }
    private String writeJson(Object o) { try { return om.writeValueAsString(o); } catch (Exception e) { throw new IllegalStateException(e); } }
    private String encode(GoalView g) { return Base64.getUrlEncoder().withoutPadding().encodeToString((g.createdAt() + "|" + g.id()).getBytes(StandardCharsets.UTF_8)); }
    private String decode(String s) { try { return new String(Base64.getUrlDecoder().decode(s), StandardCharsets.UTF_8); } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "invalid cursor"); } }
}
