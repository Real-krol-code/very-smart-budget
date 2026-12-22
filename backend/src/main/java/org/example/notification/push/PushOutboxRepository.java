package org.example.notification.push;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public class PushOutboxRepository {
    static final int MAX_ATTEMPTS = 3;
    static final long DELIVERY_WINDOW_SECONDS = 86_400;
    record Push(UUID notificationId, String recipientId, String type, String text) {}
    record Job(Push push, int attempt) {}

    private final JdbcClient jdbc;

    public PushOutboxRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void expire() {
        jdbc.sql("""
                UPDATE notification_outbox
                SET delivery_status = 'FAILED', last_error = 'RETRY_LIMIT', updated_at = now()
                WHERE delivery_status = 'PENDING' AND next_attempt_at <= now()
                  AND (attempt_count >= :attempts OR created_at <= now() - :seconds * interval '1 second')
                """).param("attempts", MAX_ATTEMPTS).param("seconds", DELIVERY_WINDOW_SECONDS).update();
    }

    Optional<Job> claim() {
        return jdbc.sql("""
                WITH candidate AS (
                    SELECT notification_id FROM notification_outbox
                    WHERE delivery_status = 'PENDING' AND next_attempt_at <= now()
                      AND attempt_count < :attempts AND created_at > now() - :seconds * interval '1 second'
                    ORDER BY next_attempt_at, notification_id
                    LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE notification_outbox o
                SET attempt_count = attempt_count + 1, updated_at = now(),
                    next_attempt_at = now() + interval '1 minute',
                    recipient_id = COALESCE(o.recipient_id, r.recipient_id)
                FROM candidate c JOIN notifications n ON n.id = c.notification_id
                LEFT JOIN notification_recipients r ON r.user_id = n.user_id
                WHERE o.notification_id = c.notification_id
                RETURNING n.id, n.notification_type, n.message, o.recipient_id, o.attempt_count
                """).param("attempts", MAX_ATTEMPTS).param("seconds", DELIVERY_WINDOW_SECONDS)
                .query((rs, row) -> new Job(new Push(rs.getObject("id", UUID.class),
                rs.getString("recipient_id"), rs.getString("notification_type"),
                rs.getString("message")), rs.getInt("attempt_count"))).optional();
    }

    void finish(Job job, String providerId, String error, long delay) {
        jdbc.sql("""
                UPDATE notification_outbox
                SET delivery_status = CASE
                        WHEN :success THEN 'ACCEPTED'
                        WHEN :delay > 0 AND now() + :delay * interval '1 second' < created_at + :seconds * interval '1 second'
                            THEN 'PENDING'
                        ELSE 'FAILED' END,
                    next_attempt_at = now() + :delay * interval '1 second',
                    provider_request_id = :provider, last_error = :error, updated_at = now()
                WHERE notification_id = :id AND attempt_count = :attempt AND delivery_status = 'PENDING'
                """).param("seconds", DELIVERY_WINDOW_SECONDS)
                .param("id", job.push().notificationId()).param("attempt", job.attempt())
                .param("success", providerId != null).param("provider", providerId)
                .param("error", error).param("delay", delay).update();
    }
}
