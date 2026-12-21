package org.example.finance;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.common.api.ApiException;
import org.example.finance.GoalDtos.ContributionCreate;
import org.example.finance.GoalDtos.ContributionResult;
import org.example.finance.GoalDtos.GoalCreate;
import org.example.finance.GoalDtos.GoalView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class GoalService {

    private record GoalRow(UUID id, String name, BigDecimal target, LocalDate deadline, BigDecimal saved) {}
    private record Idem(String hash, String body) {}

    private static final String OP_CREATE = "goal.create";
    private static final String OP_CONTRIB = "goal.contribution";
    private static final String GOAL_SELECT = """
            SELECT id, name, target_amount, target_date, saved_amount
            FROM savings_goals
            """;

    private final JdbcClient jdbc;
    private final TransactionTemplate tx;
    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();
    private final ZoneId zone;

    public GoalService(JdbcClient jdbc, PlatformTransactionManager tm,
                       @Value("${app.time-zone:UTC}") String zone) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(tm);
        this.zone = ZoneId.of(zone);
    }

    public GoalView create(UUID userId, GoalCreate r, String key) {
        requireKey(key);
        validateCreate(r);
        String hash = hash(r.name().trim() + "|" + r.targetMinor() + "|" + r.deadline());
        var ex = findIdem(userId, OP_CREATE, "goals", key);
        if (ex.isPresent()) return replay(ex.get(), hash, GoalView.class);
        try {
            return tx.execute(s -> doCreate(userId, r, key, hash));
        } catch (DataIntegrityViolationException race) {
            return replay(findIdem(userId, OP_CREATE, "goals", key).orElseThrow(() -> race), hash, GoalView.class);
        }
    }

    private GoalView doCreate(UUID userId, GoalCreate r, String key, String hash) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO savings_goals (id,user_id,name,target_amount,currency_code,target_date,saved_amount)
                VALUES (:id,:u,:n,:a,'RUB',:t,0)
                """).param("id", id).param("u", userId).param("n", r.name().trim())
                .param("a", BigDecimal.valueOf(r.targetMinor(), 2)).param("t", r.deadline()).update();
        GoalView v = progress(new GoalRow(id, r.name().trim(), BigDecimal.valueOf(r.targetMinor(), 2), r.deadline(), BigDecimal.ZERO));
        saveIdem(userId, OP_CREATE, "goals", key, hash, writeJson(v));
        return v;
    }

    @Transactional(readOnly = true)
    public GoalView view(UUID userId, UUID goalId) { return progress(find(userId, goalId)); }

    @Transactional(readOnly = true)
    public List<GoalView> list(UUID userId) {
        List<GoalRow> rows = jdbc.sql(GOAL_SELECT + " WHERE user_id=:u ORDER BY created_at DESC, id DESC")
                .param("u", userId).query((rs, n) -> map(rs)).list();
        List<GoalView> out = new ArrayList<>();
        for (GoalRow g : rows) out.add(progress(g));
        return out;
    }

    public ContributionResult contribute(UUID userId, UUID goalId, String key, ContributionCreate r) {
        requireKey(key);
        if (r == null) throw ApiException.invalid("body", "REQUIRED", "Тело запроса обязательно");
        if (r.amountMinor() == null || r.amountMinor() < 1)
            throw ApiException.invalid("amountMinor", "MIN_1", "Сумма >= 1 копейки");
        String hash = hash(goalId + "|" + r.amountMinor());
        var ex = findIdem(userId, OP_CONTRIB, goalId.toString(), key);
        if (ex.isPresent()) return replay(ex.get(), hash, ContributionResult.class);
        try {
            return tx.execute(s -> doContribute(userId, goalId, key, r, hash));
        } catch (DataIntegrityViolationException race) {
            return replay(findIdem(userId, OP_CONTRIB, goalId.toString(), key).orElseThrow(() -> race), hash, ContributionResult.class);
        }
    }

    private ContributionResult doContribute(UUID userId, UUID goalId, String key, ContributionCreate r, String hash) {
        GoalRow g = jdbc.sql(GOAL_SELECT + " WHERE id=:id AND user_id=:u FOR UPDATE")
                .param("id", goalId).param("u", userId).query((rs, n) -> map(rs)).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Цель не найдена"));
        long target = minor(g.target()), saved = minor(g.saved());
        boolean achieved = saved >= target;
        boolean overdue = g.deadline() != null && g.deadline().isBefore(LocalDate.now(zone));
        if (achieved || overdue)
            throw ApiException.violation("goalId", "GOAL_NOT_ACTIVE", "Пополнять можно только активную цель");
        long remaining = target - saved;
        if (r.amountMinor() > remaining)
            throw ApiException.violation("amountMinor", "AMOUNT_EXCEEDS_REMAINING", "Превышен остаток цели");

        UUID cid = UUID.randomUUID();
        OffsetDateTime at = jdbc.sql("""
                INSERT INTO savings_goal_contributions (id,savings_goal_id,user_id,amount)
                VALUES (:id,:g,:u,:a) RETURNING contributed_at
                """).param("id", cid).param("g", goalId).param("u", userId)
                .param("a", BigDecimal.valueOf(r.amountMinor(), 2))
                .query((rs, n) -> rs.getObject(1, OffsetDateTime.class)).single();

        long newSaved = saved + r.amountMinor();
        jdbc.sql("UPDATE savings_goals SET saved_amount=:s, goal_status=:st, updated_at=CURRENT_TIMESTAMP WHERE id=:id")
                .param("s", BigDecimal.valueOf(newSaved, 2))
                .param("st", newSaved >= target ? "COMPLETED" : "ACTIVE").param("id", goalId).update();

        GoalView goal = progress(new GoalRow(g.id(), g.name(), g.target(), g.deadline(), BigDecimal.valueOf(newSaved, 2)));
        ContributionResult result = new ContributionResult(cid, r.amountMinor(), at, goal);
        saveIdem(userId, OP_CONTRIB, goalId.toString(), key, hash, writeJson(result));
        return result;
    }

    private GoalView progress(GoalRow g) {
        long target = minor(g.target()), saved = minor(g.saved());
        long remaining = Math.max(0, target - saved);
        boolean achieved = saved >= target;
        long bp = achieved ? 10000 : BigDecimal.valueOf(saved).multiply(BigDecimal.valueOf(10000))
                .divide(BigDecimal.valueOf(target), 0, RoundingMode.FLOOR).longValueExact();
        LocalDate today = LocalDate.now(zone);
        long n = 0;
        if (g.deadline() != null && !g.deadline().isBefore(today)) {
            while (today.plusMonths(n).isBefore(g.deadline())) n++;
        }
        String status = achieved ? "ACHIEVED"
                : (g.deadline() != null && g.deadline().isBefore(today) ? "OVERDUE" : "ACTIVE");
        // обе ненулевые ветки boxed, чтобы null (OVERDUE) не распаковывался в long
        Long rec = achieved ? Long.valueOf(0L)
                : ("OVERDUE".equals(status) ? null : Long.valueOf(ceilDiv(remaining, Math.max(1, n))));
        return new GoalView(g.id(), g.name(), "RUB", target, saved, remaining, bp, g.deadline(), n, rec, status);
    }

    private static long ceilDiv(long a, long b) { return (a + b - 1) / b; }
    private static long minor(BigDecimal a) { return a.movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact(); }

    private void requireKey(String key) {
        if (key == null || key.isBlank() || key.length() > 128)
            throw ApiException.invalid("Idempotency-Key", "INVALID_IDEMPOTENCY_KEY", "Нужен Idempotency-Key длиной 1..128");
    }

    private void validateCreate(GoalCreate r) {
        if (r == null) throw ApiException.invalid("body", "REQUIRED", "Тело запроса обязательно");
        if (r.name() == null || r.name().isBlank()) throw ApiException.invalid("name", "REQUIRED", "Название обязательно");
        if (r.name().length() > 120) throw ApiException.invalid("name", "MAX_120", "Название не длиннее 120 символов");
        if (r.targetMinor() == null || r.targetMinor() < 1) throw ApiException.invalid("targetMinor", "MIN_1", "Сумма >= 1 копейки");
        if (r.deadline() == null) throw ApiException.invalid("deadline", "REQUIRED", "Дедлайн обязателен");
        if (r.deadline().isBefore(LocalDate.now(zone)))
            throw ApiException.violation("deadline", "DEADLINE_IN_PAST", "Дедлайн не может быть в прошлом");
    }

    private <T> T replay(Idem ex, String hash, Class<T> type) {
        if (!ex.hash().equals(hash))
            throw new ApiException(HttpStatus.CONFLICT, "CONFLICT", "Idempotency-Key использован с другим телом");
        try { return om.readValue(ex.body(), type); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    private Optional<Idem> findIdem(UUID userId, String operation, String resourceId, String key) {
        return jdbc.sql("""
                SELECT request_hash, response_body::text AS body
                FROM idempotency_records
                WHERE user_id=:u AND operation=:op AND resource_id=:rid AND idempotency_key=:key
                  AND expires_at > CURRENT_TIMESTAMP
                """).param("u", userId).param("op", operation).param("rid", resourceId).param("key", key)
                .query((rs, n) -> new Idem(rs.getString("request_hash"), rs.getString("body"))).optional();
    }

    private void saveIdem(UUID userId, String operation, String resourceId, String key, String hash, String body) {
        jdbc.sql("""
                INSERT INTO idempotency_records
                    (user_id,operation,resource_id,idempotency_key,request_hash,response_status,response_body,expires_at)
                VALUES (:u,:op,:rid,:key,:h,201,CAST(:b AS jsonb),CURRENT_TIMESTAMP + INTERVAL '24 hours')
                """).param("u", userId).param("op", operation).param("rid", resourceId).param("key", key)
                .param("h", hash).param("b", body).update();
    }

    private GoalRow find(UUID u, UUID id) {
        return jdbc.sql(GOAL_SELECT + " WHERE id=:id AND user_id=:u").param("id", id).param("u", u)
                .query((rs, n) -> map(rs)).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Цель не найдена"));
    }

    private GoalRow map(ResultSet rs) throws SQLException {
        return new GoalRow(rs.getObject("id", UUID.class), rs.getString("name"),
                rs.getBigDecimal("target_amount"), rs.getObject("target_date", LocalDate.class),
                rs.getBigDecimal("saved_amount"));
    }

    private String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    String writeJson(Object o) { try { return om.writeValueAsString(o); } catch (Exception e) { throw new IllegalStateException(e); } }
}