package org.example.goal;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.commons.codec.digest.DigestUtils;
import org.example.common.api.ApiException;
import org.example.goal.GoalDtos.ContributionCreate;
import org.example.goal.GoalDtos.ContributionResult;
import org.example.goal.GoalDtos.GoalCreate;
import org.example.goal.GoalDtos.GoalView;
import org.example.goal.GoalRepository.GoalRow;
import org.example.goal.GoalRepository.SavedResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@Service
public class GoalService {

    private static final String OP_CREATE = "goal.create";
    private static final String OP_CONTRIB = "goal.contribution";

    private final GoalRepository goals;
    private final TransactionTemplate tx;
    private final ObjectMapper om = new ObjectMapper().findAndRegisterModules();
    private final ZoneId zone;

    public GoalService(GoalRepository goals, PlatformTransactionManager tm,
                       @Value("${app.time-zone:UTC}") String zone) {
        this.goals = goals;
        this.tx = new TransactionTemplate(tm);
        this.zone = ZoneId.of(zone);
    }

    public GoalView create(UUID userId, GoalCreate r, String key) {
        requireKey(key);
        validateCreate(r);
        String hash = hash(r.name().trim() + "|" + r.targetMinor() + "|" + r.deadline());
        var saved = goals.findResponse(userId, OP_CREATE, "goals", key);
        if (saved.isPresent()) return replay(saved.get(), hash, GoalView.class);
        try {
            return tx.execute(s -> doCreate(userId, r, key, hash));
        } catch (DataIntegrityViolationException race) {
            var winner = goals.findResponse(userId, OP_CREATE, "goals", key).orElseThrow(() -> race);
            return replay(winner, hash, GoalView.class);
        }
    }

    private GoalView doCreate(UUID userId, GoalCreate r, String key, String hash) {
        GoalRow goal = new GoalRow(UUID.randomUUID(), r.name().trim(),
                BigDecimal.valueOf(r.targetMinor(), 2), r.deadline(), BigDecimal.ZERO);
        goals.insert(userId, goal);
        GoalView result = progress(goal);
        goals.saveResponse(userId, OP_CREATE, "goals", key, hash, writeJson(result));
        return result;
    }

    @Transactional(readOnly = true)
    public GoalView view(UUID userId, UUID goalId) {
        return progress(find(userId, goalId, false));
    }

    @Transactional(readOnly = true)
    public List<GoalView> list(UUID userId) {
        return goals.list(userId).stream().map(this::progress).toList();
    }

    private GoalRow find(UUID userId, UUID goalId, boolean lock) {
        return goals.find(userId, goalId, lock)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Цель не найдена"));
    }

    public ContributionResult contribute(UUID userId, UUID goalId, String key, ContributionCreate r) {
        requireKey(key);
        if (r == null) throw ApiException.invalid("body", "REQUIRED", "Тело запроса обязательно");
        if (r.amountMinor() == null || r.amountMinor() < 1)
            throw ApiException.invalid("amountMinor", "MIN_1", "Сумма >= 1 копейки");
        String hash = hash(goalId + "|" + r.amountMinor());
        var saved = goals.findResponse(userId, OP_CONTRIB, goalId.toString(), key);
        if (saved.isPresent()) return replay(saved.get(), hash, ContributionResult.class);
        try {
            return tx.execute(s -> doContribute(userId, goalId, key, r, hash));
        } catch (DataIntegrityViolationException race) {
            var winner = goals.findResponse(userId, OP_CONTRIB, goalId.toString(), key).orElseThrow(() -> race);
            return replay(winner, hash, ContributionResult.class);
        }
    }

    private ContributionResult doContribute(UUID userId, UUID goalId, String key, ContributionCreate r, String hash) {
        GoalRow g = find(userId, goalId, true);
        long target = minor(g.target()), saved = minor(g.saved());
        boolean achieved = saved >= target;
        boolean overdue = g.deadline() != null && g.deadline().isBefore(LocalDate.now(zone));
        if (achieved || overdue)
            throw ApiException.violation("goalId", "GOAL_NOT_ACTIVE", "Пополнять можно только активную цель");
        long remaining = target - saved;
        if (r.amountMinor() > remaining)
            throw ApiException.violation("amountMinor", "AMOUNT_EXCEEDS_REMAINING", "Превышен остаток цели");

        UUID contributionId = UUID.randomUUID();
        OffsetDateTime contributedAt = goals.insertContribution(userId, goalId, contributionId,
                BigDecimal.valueOf(r.amountMinor(), 2));

        long newSaved = saved + r.amountMinor();
        BigDecimal savedAmount = BigDecimal.valueOf(newSaved, 2);
        goals.updateProgress(userId, goalId, savedAmount, newSaved >= target ? "COMPLETED" : "ACTIVE");

        GoalView goal = progress(new GoalRow(g.id(), g.name(), g.target(), g.deadline(), savedAmount));
        ContributionResult result = new ContributionResult(contributionId, r.amountMinor(), contributedAt, goal);
        goals.saveResponse(userId, OP_CONTRIB, goalId.toString(), key, hash, writeJson(result));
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

    private <T> T replay(SavedResponse ex, String hash, Class<T> type) {
        if (!ex.hash().equals(hash))
            throw new ApiException(HttpStatus.CONFLICT, "CONFLICT", "Idempotency-Key использован с другим телом");
        try { return om.readValue(ex.body(), type); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    private String hash(String value) {
        return DigestUtils.sha256Hex(value.getBytes(StandardCharsets.UTF_8));
    }

    String writeJson(Object o) { try { return om.writeValueAsString(o); } catch (Exception e) { throw new IllegalStateException(e); } }
}
