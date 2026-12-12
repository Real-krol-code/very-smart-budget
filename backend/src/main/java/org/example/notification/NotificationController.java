package org.example.notification;

import org.example.auth.domain.Actor;
import org.example.common.api.ApiException;
import org.example.common.api.EventCursor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/v1/notifications")
public class NotificationController {
    private final NotificationRepository notifications;
    private final EventCursor cursors;

    public NotificationController(NotificationRepository notifications, EventCursor cursors) {
        this.notifications = notifications;
        this.cursors = cursors;
    }

    @GetMapping
    public EventCursor.Page<Notification.Summary> list(@AuthenticationPrincipal Actor actor,
                                          @RequestParam(required = false) String cursor,
                                          @RequestParam(defaultValue = "50") int limit) {
        UUID user = actor.userId();
        String scope = "notifications/" + user;
        var position = cursors.decode(cursor, scope, limit);
        var rows = notifications.page(user, position, limit + 1);
        return cursors.page(rows, limit, scope);
    }

    @GetMapping("/{notificationId}")
    public Notification detail(@AuthenticationPrincipal Actor actor, @PathVariable UUID notificationId) {
        return notifications.find(actor.userId(), notificationId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                        "Уведомление не найдено"));
    }
}
