package org.example.notifier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

@RestController
public class PushController {

    public record PushRequest(UUID notificationId, String recipientId, String type, String text) {}
    public record Ack(String status, UUID notificationId, String deliveryRequestId) {}
    public record Delivered(UUID notificationId, String recipientId, String deliveryRequestId, OffsetDateTime at) {}

    private final List<Delivered> delivered = new CopyOnWriteArrayList<>();
    private final Map<String, String> byIdempotencyKey = new ConcurrentHashMap<>();
    private final String token;

    public PushController(@Value("${notification.service-token}") String token) {
        this.token = token;
    }

    @PostMapping("/v1/push-notifications")
    public ResponseEntity<?> push(
            @RequestHeader(value = "Authorization", required = false) String authorization,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestBody PushRequest request) {

        if (!("Bearer " + token).equals(authorization)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        // симуляция сбоев для проверки ретраев/FAILED (А4)
        if (request.recipientId() != null && request.recipientId().contains("fail")) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .header("Retry-After", "2").body(Map.of("status", "UNAVAILABLE"));
        }
        if (request.recipientId() != null && request.recipientId().contains("reject")) {
            return ResponseEntity.badRequest().body(Map.of("status", "REJECTED"));
        }
        String deliveryId = byIdempotencyKey.computeIfAbsent(
                idempotencyKey == null ? UUID.randomUUID().toString() : idempotencyKey,
                k -> UUID.randomUUID().toString());
        delivered.add(new Delivered(request.notificationId(), request.recipientId(), deliveryId, OffsetDateTime.now()));
        return ResponseEntity.accepted()
                .body(new Ack("ACCEPTED", request.notificationId(), deliveryId));
    }

    @GetMapping("/test/delivered")
    public List<Delivered> delivered() {
        return List.copyOf(delivered);
    }
}

