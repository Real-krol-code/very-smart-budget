package org.example.notification.push;

import org.example.notification.push.PushOutboxRepository.Job;
import org.example.notification.push.PushOutboxRepository.Push;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
@ConditionalOnProperty(name = "app.push.enabled", havingValue = "true")
public class PushWorker {
    private static final int BATCH_SIZE = 20;
    private static final int FIRST_RETRY_SECONDS = 1;
    private static final int SECOND_RETRY_SECONDS = 4;
    private final PushOutboxRepository outbox;
    private final URI endpoint;
    private final String token;
    private final JsonMapper json = JsonMapper.builder().build();
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    public PushWorker(PushOutboxRepository outbox, @Value("${app.push.base-url}") String baseUrl,
                      @Value("${app.push.token}") String token) {
        this.outbox = outbox;
        this.endpoint = URI.create(baseUrl.replaceFirst("/+$", "") + "/v1/push-notifications");
        if (endpoint.getHost() == null || token.isBlank()) {
            throw new IllegalArgumentException("Invalid push configuration");
        }
        this.token = token;
    }

    @Scheduled(fixedDelayString = "${app.push.poll-ms:1000}")
    public void dispatch() {
        outbox.expire();
        for (int i = 0; i < BATCH_SIZE && !Thread.currentThread().isInterrupted(); i++) {
            var next = outbox.claim();
            if (next.isEmpty()) {
                break;
            }
            send(next.get());
        }
    }

    private void send(Job job) {
        Push push = job.push();
        if (push.recipientId() == null) {
            outbox.finish(job, null, "NO_RECIPIENT", 0);
            return;
        }
        try {
            var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(6))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + token)
                    .header("Idempotency-Key", push.notificationId().toString())
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(push))).build();
            var response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status == 202) {
                var body = json.readTree(response.body());
                String id = body.path("deliveryRequestId").asString("");
                if ("ACCEPTED".equals(body.path("status").asString(""))
                        && push.notificationId().toString().equals(body.path("notificationId").asString(""))
                        && !id.isBlank() && id.length() <= 128) {
                    outbox.finish(job, id, null, 0);
                } else {
                    outbox.finish(job, null, "INVALID_ACK", 0);
                }
            } else if (status == 429 || status >= 500) {
                long delay = response.headers().firstValue("Retry-After").map(PushWorker::seconds).orElse(0L);
                retry(job, "HTTP_" + status, delay);
            } else {
                outbox.finish(job, null, "HTTP_" + status, 0);
            }
        } catch (IOException ex) {
            retry(job, "NETWORK_ERROR", 0);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            retry(job, "INTERRUPTED", 0);
        } catch (JacksonException ex) {
            outbox.finish(job, null, "INVALID_ACK", 0);
        }
    }

    private static long seconds(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private void retry(Job job, String error, long delay) {
        long seconds = Math.max(job.attempt() == 1 ? FIRST_RETRY_SECONDS : SECOND_RETRY_SECONDS, delay);
        outbox.finish(job, null, error, job.attempt() < PushOutboxRepository.MAX_ATTEMPTS
                && seconds < PushOutboxRepository.DELIVERY_WINDOW_SECONDS ? seconds : 0);
    }
}
