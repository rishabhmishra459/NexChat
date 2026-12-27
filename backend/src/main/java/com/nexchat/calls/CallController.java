package com.nexchat.calls;

import com.nexchat.common.exception.ApiException;
import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.security.UserPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/calls")
public class CallController {

    private final CallHistoryRepository repository;
    private final ConversationMemberRepository memberRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final String stunUrls;
    private final String turnUrl;
    private final String turnUsername;
    private final String turnCredential;

    public CallController(
            CallHistoryRepository repository,
            ConversationMemberRepository memberRepository,
            SimpMessagingTemplate messagingTemplate,
            @Value("${nexchat.webrtc.stun-urls:stun:stun.l.google.com:19302}") String stunUrls,
            @Value("${nexchat.webrtc.turn-url:}") String turnUrl,
            @Value("${nexchat.webrtc.turn-username:}") String turnUsername,
            @Value("${nexchat.webrtc.turn-credential:}") String turnCredential
    ) {
        this.repository = repository;
        this.memberRepository = memberRepository;
        this.messagingTemplate = messagingTemplate;
        this.stunUrls = stunUrls;
        this.turnUrl = turnUrl;
        this.turnUsername = turnUsername;
        this.turnCredential = turnCredential;
    }

    public record StartCallRequest(@NotNull UUID conversationId, @NotNull UUID calleeId, @NotNull String callType) {}
    public record SignalMessage(UUID callId, UUID toUserId, String signalType, Object payload) {}

    @GetMapping("/ice-servers")
    public ResponseEntity<Map<String, Object>> iceServers() {
        List<Map<String, Object>> servers = new ArrayList<>();
        for (String url : stunUrls.split(",")) {
            if (!url.isBlank()) servers.add(Map.of("urls", url.trim()));
        }
        if (turnUrl != null && !turnUrl.isBlank()) {
            servers.add(Map.of(
                    "urls", turnUrl,
                    "username", turnUsername,
                    "credential", turnCredential
            ));
        }
        return ResponseEntity.ok(Map.of("iceServers", servers));
    }

    @GetMapping("/history")
    public ResponseEntity<List<CallHistory>> history(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(repository.findByCallerIdOrCalleeIdOrderByStartedAtDesc(
                principal.getId(), principal.getId()));
    }

    @PostMapping
    public ResponseEntity<CallHistory> startCall(
            @Valid @RequestBody StartCallRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!memberRepository.existsByIdConversationIdAndIdUserId(req.conversationId(), principal.getId())
                || !memberRepository.existsByIdConversationIdAndIdUserId(req.conversationId(), req.calleeId())) {
            throw ApiException.forbidden("FORBIDDEN", "Both users must belong to the conversation");
        }
        CallHistory call = new CallHistory();
        call.setConversationId(req.conversationId());
        call.setCallerId(principal.getId());
        call.setCalleeId(req.calleeId());
        call.setCallType("VIDEO".equalsIgnoreCase(req.callType()) ? "VIDEO" : "VOICE");
        call.setStatus("RINGING");
        call = repository.save(call);

        messagingTemplate.convertAndSend("/topic/users/" + req.calleeId() + "/calls",
                Map.of("event", "INCOMING_CALL", "call", call, "callerName", principal.getUsername()));
        return ResponseEntity.ok(call);
    }

    @PatchMapping("/{callId}/status")
    public ResponseEntity<CallHistory> updateStatus(
            @PathVariable UUID callId,
            @RequestParam String status,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        CallHistory call = repository.findById(callId)
                .orElseThrow(() -> ApiException.notFound("CALL_NOT_FOUND", "Call not found"));
        if (!call.getCallerId().equals(principal.getId()) && !call.getCalleeId().equals(principal.getId())) {
            throw ApiException.forbidden("FORBIDDEN", "Not a participant of this call");
        }
        String normalized = status.toUpperCase();
        call.setStatus(normalized);
        if ("ACCEPTED".equals(normalized) && call.getAnsweredAt() == null) {
            call.setAnsweredAt(Instant.now());
        } else if ("ENDED".equals(normalized) || "REJECTED".equals(normalized) || "MISSED".equals(normalized)) {
            call.setEndedAt(Instant.now());
            if (call.getAnsweredAt() != null) {
                call.setDurationSec((int) Duration.between(call.getAnsweredAt(), call.getEndedAt()).getSeconds());
            }
        }
        call = repository.save(call);

        UUID other = call.getCallerId().equals(principal.getId()) ? call.getCalleeId() : call.getCallerId();
        messagingTemplate.convertAndSend("/topic/users/" + other + "/calls",
                Map.of("event", "CALL_STATUS", "call", call));
        return ResponseEntity.ok(call);
    }

    // Relays WebRTC SDP offer/answer and ICE candidates ONLY — media travels directly via WebRTC DTLS-SRTP.
    @MessageMapping("/calls.signal")
    public void signal(@Payload SignalMessage msg, Principal principal) {
        if (principal instanceof UsernamePasswordAuthenticationToken token
                && token.getPrincipal() instanceof UserPrincipal up) {
            messagingTemplate.convertAndSend("/topic/users/" + msg.toUserId() + "/calls", Map.of(
                    "event", "WEBRTC_SIGNAL",
                    "callId", msg.callId(),
                    "fromUserId", up.getId(),
                    "signalType", msg.signalType(),
                    "payload", msg.payload()
            ));
        }
    }
}
