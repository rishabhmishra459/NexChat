package com.nexchat.notifications;

import com.nexchat.common.dto.PageResponse;
import com.nexchat.common.exception.ApiException;
import com.nexchat.security.UserPrincipal;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private final NotificationRepository repository;
    private final SimpMessagingTemplate messagingTemplate;

    public NotificationController(NotificationRepository repository, SimpMessagingTemplate messagingTemplate) {
        this.repository = repository;
        this.messagingTemplate = messagingTemplate;
    }

    public Notification push(UUID userId, String type, String title, String body, String link) {
        Notification saved = repository.save(new Notification(userId, type, title, body, link));
        messagingTemplate.convertAndSendToUser(userId.toString(), "/queue/notifications", saved);
        return saved;
    }

    @GetMapping
    public ResponseEntity<PageResponse<Notification>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<Notification> result = repository.findByUserIdOrderByCreatedAtDesc(principal.getId(), PageRequest.of(page, Math.min(size, 50)));
        return ResponseEntity.ok(new PageResponse<>(result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext()));
    }

    @GetMapping("/unread-count")
    public ResponseEntity<Map<String, Long>> unreadCount(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(Map.of("count", repository.countByUserIdAndReadFalse(principal.getId())));
    }

    @PatchMapping("/{id}/read")
    public ResponseEntity<Notification> markRead(@PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
        Notification n = repository.findById(id)
                .orElseThrow(() -> ApiException.notFound("NOT_FOUND", "Notification not found"));
        if (!n.getUserId().equals(principal.getId())) {
            throw ApiException.forbidden("FORBIDDEN", "Cannot modify another user's notification");
        }
        n.setRead(true);
        return ResponseEntity.ok(repository.save(n));
    }
}
