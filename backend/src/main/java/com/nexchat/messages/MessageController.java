package com.nexchat.messages;

import com.nexchat.common.dto.PageResponse;
import com.nexchat.common.exception.ApiException;
import com.nexchat.conversations.Conversation;
import com.nexchat.conversations.ConversationMember;
import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.conversations.ConversationRepository;
import com.nexchat.security.RateLimitService;
import com.nexchat.security.UserPrincipal;
import com.nexchat.users.User;
import com.nexchat.users.UserRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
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
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/conversations/{conversationId}/messages")
public class MessageController {

    private final MessageRepository messageRepository;
    private final MessageReactionRepository reactionRepository;
    private final ReadReceiptRepository receiptRepository;
    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final SimpMessagingTemplate messagingTemplate;
    private final RateLimitService rateLimitService;

    public MessageController(
            MessageRepository messageRepository,
            MessageReactionRepository reactionRepository,
            ReadReceiptRepository receiptRepository,
            ConversationRepository conversationRepository,
            ConversationMemberRepository memberRepository,
            UserRepository userRepository,
            SimpMessagingTemplate messagingTemplate,
            RateLimitService rateLimitService
    ) {
        this.messageRepository = messageRepository;
        this.reactionRepository = reactionRepository;
        this.receiptRepository = receiptRepository;
        this.conversationRepository = conversationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.messagingTemplate = messagingTemplate;
        this.rateLimitService = rateLimitService;
    }

    public record SendMessageRequest(
            @NotBlank @Size(max = 8000) String content,
            UUID replyToId,
            String type
    ) {}
    public record EditMessageRequest(@NotBlank @Size(max = 8000) String content) {}
    public record ReactionRequest(@NotBlank @Size(max = 16) String emoji) {}
    public record TypingEvent(UUID conversationId, UUID userId, String username, boolean typing) {}
    public record MessageDto(
            UUID id, UUID conversationId, UUID senderId, String senderName, String senderAvatar,
            UUID replyToId, String content, String type, boolean aiGenerated,
            boolean edited, boolean deleted, Instant deliveredAt, Instant createdAt,
            Map<String, Long> reactions, List<UUID> readBy
    ) {}

    @GetMapping
    public ResponseEntity<PageResponse<MessageDto>> list(
            @PathVariable UUID conversationId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "30") int size,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertMember(conversationId, principal.getId());
        Page<Message> result = messageRepository.findByConversationIdOrderByCreatedAtDesc(
                conversationId, PageRequest.of(page, Math.min(size, 100)));
        List<MessageDto> items = toDtoBatch(result.getContent());
        return ResponseEntity.ok(new PageResponse<>(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext()));
    }

    @GetMapping("/search")
    public ResponseEntity<PageResponse<MessageDto>> search(
            @PathVariable UUID conversationId,
            @RequestParam String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertMember(conversationId, principal.getId());
        Page<Message> result = messageRepository.searchInConversation(
                conversationId, q.trim(), PageRequest.of(page, Math.min(size, 50)));
        List<MessageDto> items = toDtoBatch(result.getContent());
        return ResponseEntity.ok(new PageResponse<>(items, result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages(), result.hasNext()));
    }

    @PostMapping
    @Transactional
    public ResponseEntity<MessageDto> send(
            @PathVariable UUID conversationId,
            @Valid @RequestBody SendMessageRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        rateLimitService.checkLimit("msg:" + principal.getId(), 60, Duration.ofMinutes(1));
        assertMember(conversationId, principal.getId());
        Message saved = createAndBroadcast(conversationId, principal.getId(), req.content(),
                req.replyToId(), req.type() != null ? req.type() : "TEXT", false);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(saved));
    }

    @PatchMapping("/{messageId}")
    @Transactional
    public ResponseEntity<MessageDto> edit(
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody EditMessageRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertMember(conversationId, principal.getId());
        Message msg = messageRepository.findById(messageId)
                .orElseThrow(() -> ApiException.notFound("MESSAGE_NOT_FOUND", "Message not found"));
        if (!msg.getConversationId().equals(conversationId) || !principal.getId().equals(msg.getSenderId())) {
            throw ApiException.forbidden("FORBIDDEN", "You can only edit your own messages");
        }
        msg.setContent(req.content().trim());
        msg.setEdited(true);
        MessageDto dto = toDto(messageRepository.save(msg));
        messagingTemplate.convertAndSend("/topic/conversations/" + conversationId, Map.of("event", "MESSAGE_UPDATED", "message", dto));
        return ResponseEntity.ok(dto);
    }

    @DeleteMapping("/{messageId}")
    @Transactional
    public ResponseEntity<Map<String, String>> delete(
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertMember(conversationId, principal.getId());
        Message msg = messageRepository.findById(messageId)
                .orElseThrow(() -> ApiException.notFound("MESSAGE_NOT_FOUND", "Message not found"));
        if (!msg.getConversationId().equals(conversationId) || !principal.getId().equals(msg.getSenderId())) {
            throw ApiException.forbidden("FORBIDDEN", "You can only delete your own messages");
        }
        msg.setDeleted(true);
        msg.setContent("");
        MessageDto dto = toDto(messageRepository.save(msg));
        messagingTemplate.convertAndSend("/topic/conversations/" + conversationId, Map.of("event", "MESSAGE_DELETED", "message", dto));
        return ResponseEntity.ok(Map.of("message", "Deleted"));
    }

    @PostMapping("/{messageId}/reactions")
    @Transactional
    public ResponseEntity<MessageDto> toggleReaction(
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId,
            @Valid @RequestBody ReactionRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertMember(conversationId, principal.getId());
        Message msg = messageRepository.findById(messageId)
                .orElseThrow(() -> ApiException.notFound("MESSAGE_NOT_FOUND", "Message not found"));
        MessageReaction.ReactionId rid = new MessageReaction.ReactionId(messageId, principal.getId(), req.emoji().trim());
        if (reactionRepository.existsById(rid)) {
            reactionRepository.deleteById(rid);
        } else {
            reactionRepository.save(new MessageReaction(messageId, principal.getId(), req.emoji().trim()));
        }
        MessageDto dto = toDto(msg);
        messagingTemplate.convertAndSend("/topic/conversations/" + conversationId, Map.of("event", "MESSAGE_REACTION", "message", dto));
        return ResponseEntity.ok(dto);
    }

    @PostMapping("/{messageId}/read")
    @Transactional
    public ResponseEntity<Map<String, String>> markRead(
            @PathVariable UUID conversationId,
            @PathVariable UUID messageId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        ConversationMember member = assertMember(conversationId, principal.getId());
        ReadReceipt.ReceiptId rid = new ReadReceipt.ReceiptId(messageId, principal.getId());
        if (!receiptRepository.existsById(rid)) {
            receiptRepository.save(new ReadReceipt(messageId, principal.getId()));
        }
        member.setLastReadMessageId(messageId);
        member.setLastReadAt(Instant.now());
        memberRepository.save(member);
        messagingTemplate.convertAndSend("/topic/conversations/" + conversationId,
                Map.of("event", "READ_RECEIPT", "messageId", messageId, "userId", principal.getId()));
        return ResponseEntity.ok(Map.of("message", "Marked as read"));
    }

    @MessageMapping("/chat.typing")
    public void typing(@Payload TypingEvent event, Principal principal) {
        if (principal instanceof UsernamePasswordAuthenticationToken token
                && token.getPrincipal() instanceof UserPrincipal up) {
            if (memberRepository.existsByIdConversationIdAndIdUserId(event.conversationId(), up.getId())) {
                TypingEvent safe = new TypingEvent(event.conversationId(), up.getId(), up.getUsername(), event.typing());
                messagingTemplate.convertAndSend("/topic/conversations/" + event.conversationId() + "/typing", safe);
            }
        }
    }

    public Message createAndBroadcast(UUID conversationId, UUID senderId, String content,
                                      UUID replyToId, String type, boolean aiGenerated) {
        Message msg = new Message();
        msg.setConversationId(conversationId);
        msg.setSenderId(senderId);
        msg.setReplyToId(replyToId);
        msg.setContent(content);
        msg.setType(type);
        msg.setAiGenerated(aiGenerated);
        msg.setDeliveredAt(Instant.now());
        msg = messageRepository.save(msg);

        Conversation conv = conversationRepository.findById(conversationId).orElse(null);
        if (conv != null) {
            conv.setLastMessageAt(msg.getCreatedAt());
            conversationRepository.save(conv);
        }

        MessageDto dto = toDto(msg);
        Map<String, Object> payload = Map.of("event", "MESSAGE_CREATED", "message", dto);
        messagingTemplate.convertAndSend("/topic/conversations/" + conversationId, payload);

        for (ConversationMember member : memberRepository.findByIdConversationId(conversationId)) {
            messagingTemplate.convertAndSend("/topic/users/" + member.getId().getUserId() + "/messages", payload);
        }
        return msg;
    }

    private List<MessageDto> toDtoBatch(List<Message> messages) {
        if (messages.isEmpty()) return List.of();
        List<UUID> msgIds = messages.stream().map(Message::getId).toList();
        Set<UUID> senderIds = new HashSet<>();
        for (Message m : messages) {
            if (m.getSenderId() != null && !m.isAiGenerated()) {
                senderIds.add(m.getSenderId());
            }
        }
        Map<UUID, User> usersById = new HashMap<>();
        if (!senderIds.isEmpty()) {
            userRepository.findAllById(senderIds).forEach(u -> usersById.put(u.getId(), u));
        }
        Map<UUID, Map<String, Long>> reactionsByMsg = reactionRepository.findByIdMessageIdIn(msgIds).stream()
                .collect(Collectors.groupingBy(
                        r -> r.getId().getMessageId(),
                        Collectors.groupingBy(r -> r.getId().getEmoji(), Collectors.counting())));
        Map<UUID, List<UUID>> readsByMsg = receiptRepository.findByIdMessageIdIn(msgIds).stream()
                .collect(Collectors.groupingBy(
                        r -> r.getId().getMessageId(),
                        Collectors.mapping(r -> r.getId().getUserId(), Collectors.toList())));

        return messages.stream().map(m -> {
            String senderName = m.isAiGenerated() ? "NexChat AI" : "Deleted User";
            String senderAvatar = null;
            if (m.getSenderId() != null && !m.isAiGenerated()) {
                User u = usersById.get(m.getSenderId());
                if (u != null) {
                    senderName = u.getDisplayName();
                    senderAvatar = u.getAvatarUrl();
                }
            }
            return new MessageDto(m.getId(), m.getConversationId(), m.getSenderId(), senderName, senderAvatar,
                    m.getReplyToId(), m.isDeleted() ? "" : m.getContent(), m.getType(), m.isAiGenerated(),
                    m.isEdited(), m.isDeleted(), m.getDeliveredAt(), m.getCreatedAt(),
                    reactionsByMsg.getOrDefault(m.getId(), Map.of()),
                    readsByMsg.getOrDefault(m.getId(), List.of()));
        }).toList();
    }

    public MessageDto toDto(Message m) {
        String senderName = m.isAiGenerated() ? "NexChat AI" : "Deleted User";
        String senderAvatar = null;
        if (m.getSenderId() != null && !m.isAiGenerated()) {
            User u = userRepository.findById(m.getSenderId()).orElse(null);
            if (u != null) {
                senderName = u.getDisplayName();
                senderAvatar = u.getAvatarUrl();
            }
        }
        Map<String, Long> reactions = reactionRepository.findByIdMessageId(m.getId()).stream()
                .collect(Collectors.groupingBy(r -> r.getId().getEmoji(), Collectors.counting()));
        List<UUID> readBy = receiptRepository.findByIdMessageId(m.getId()).stream()
                .map(r -> r.getId().getUserId()).toList();
        return new MessageDto(m.getId(), m.getConversationId(), m.getSenderId(), senderName, senderAvatar,
                m.getReplyToId(), m.isDeleted() ? "" : m.getContent(), m.getType(), m.isAiGenerated(),
                m.isEdited(), m.isDeleted(), m.getDeliveredAt(), m.getCreatedAt(), reactions, readBy);
    }

    private ConversationMember assertMember(UUID conversationId, UUID userId) {
        return memberRepository.findByIdConversationIdAndIdUserId(conversationId, userId)
                .orElseThrow(() -> ApiException.forbidden("FORBIDDEN_CONVERSATION", "Access denied to conversation"));
    }
}
