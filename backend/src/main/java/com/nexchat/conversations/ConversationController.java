package com.nexchat.conversations;

import com.nexchat.common.exception.ApiException;
import com.nexchat.messages.Message;
import com.nexchat.messages.MessageRepository;
import com.nexchat.security.UserPrincipal;
import com.nexchat.users.User;
import com.nexchat.users.UserBlockRepository;
import com.nexchat.users.UserRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/v1/conversations")
public class ConversationController {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final UserRepository userRepository;
    private final UserBlockRepository blockRepository;
    private final MessageRepository messageRepository;

    public ConversationController(
            ConversationRepository conversationRepository,
            ConversationMemberRepository memberRepository,
            UserRepository userRepository,
            UserBlockRepository blockRepository,
            MessageRepository messageRepository
    ) {
        this.conversationRepository = conversationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
        this.blockRepository = blockRepository;
        this.messageRepository = messageRepository;
    }

    public record CreateDirectRequest(@NotNull UUID targetUserId) {}
    public record CreateGroupRequest(
            @NotBlank @Size(min = 2, max = 150) String title,
            @Size(max = 500) String description,
            @NotEmpty List<UUID> memberIds
    ) {}
    public record MemberDto(UUID userId, String username, String displayName, String avatarUrl,
                            boolean online, Instant lastSeenAt, String role) {}
    public record ConversationDto(
            UUID id, String type, String title, String description, String avatarUrl,
            boolean archived, long unreadCount, String lastMessagePreview,
            Instant lastMessageAt, Instant createdAt, List<MemberDto> members
    ) {}

    @GetMapping
    public ResponseEntity<List<ConversationDto>> list(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestParam(defaultValue = "false") boolean archived
    ) {
        List<ConversationMember> memberships = memberRepository.findByIdUserId(principal.getId()).stream()
                .filter(m -> m.isArchived() == archived)
                .toList();
        if (memberships.isEmpty()) {
            return ResponseEntity.ok(List.of());
        }

        List<UUID> convIds = memberships.stream().map(m -> m.getId().getConversationId()).toList();
        Map<UUID, Conversation> convMap = new HashMap<>();
        conversationRepository.findAllById(convIds).forEach(c -> convMap.put(c.getId(), c));

        Map<UUID, List<ConversationMember>> membersByConv = memberRepository.findByIdConversationIdIn(convIds).stream()
                .collect(java.util.stream.Collectors.groupingBy(m -> m.getId().getConversationId()));

        Set<UUID> allUserIds = new HashSet<>();
        membersByConv.values().forEach(list -> list.forEach(m -> allUserIds.add(m.getId().getUserId())));
        Map<UUID, User> usersById = new HashMap<>();
        userRepository.findAllById(allUserIds).forEach(u -> usersById.put(u.getId(), u));

        List<ConversationDto> result = memberships.stream()
                .map(m -> {
                    Conversation c = convMap.get(m.getId().getConversationId());
                    if (c == null) return null;
                    return toDtoBatch(c, m, principal.getId(),
                            membersByConv.getOrDefault(c.getId(), List.of()), usersById);
                })
                .filter(Objects::nonNull)
                .sorted(Comparator.comparing(
                        (ConversationDto d) -> d.lastMessageAt() != null ? d.lastMessageAt() : d.createdAt(),
                        Comparator.reverseOrder()))
                .toList();

        return ResponseEntity.ok(result);
    }

    @PostMapping("/direct")
    @Transactional
    public ResponseEntity<ConversationDto> createOrGetDirect(
            @Valid @RequestBody CreateDirectRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal.getId().equals(req.targetUserId())) {
            throw ApiException.badRequest("INVALID_DIRECT", "Cannot create a direct conversation with yourself");
        }
        User target = userRepository.findById(req.targetUserId())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "Target user not found"));
        if (blockRepository.existsByIdBlockerIdAndIdBlockedId(req.targetUserId(), principal.getId())) {
            throw ApiException.forbidden("USER_BLOCKED", "You cannot message this user");
        }

        String directKey = buildDirectKey(principal.getId(), target.getId());
        Conversation conv = conversationRepository.findByDirectKey(directKey).orElseGet(() -> {
            Conversation c = new Conversation();
            c.setType("DIRECT");
            c.setDirectKey(directKey);
            c.setCreatedBy(principal.getId());
            c = conversationRepository.save(c);
            memberRepository.save(new ConversationMember(c.getId(), principal.getId(), "MEMBER"));
            memberRepository.save(new ConversationMember(c.getId(), target.getId(), "MEMBER"));
            return c;
        });

        ConversationMember me = memberRepository.findByIdConversationIdAndIdUserId(conv.getId(), principal.getId()).orElseThrow();
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(conv, me, principal.getId()));
    }

    @PostMapping("/group")
    @Transactional
    public ResponseEntity<ConversationDto> createGroup(
            @Valid @RequestBody CreateGroupRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        Conversation conv = new Conversation();
        conv.setType("GROUP");
        conv.setTitle(req.title().trim());
        conv.setDescription(req.description() != null ? req.description().trim() : null);
        conv.setCreatedBy(principal.getId());
        conv = conversationRepository.save(conv);

        ConversationMember owner = memberRepository.save(new ConversationMember(conv.getId(), principal.getId(), "OWNER"));
        Set<UUID> uniqueMembers = new HashSet<>(req.memberIds());
        uniqueMembers.remove(principal.getId());
        for (UUID uid : uniqueMembers) {
            if (userRepository.existsById(uid)) {
                memberRepository.save(new ConversationMember(conv.getId(), uid, "MEMBER"));
            }
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(conv, owner, principal.getId()));
    }

    @PostMapping("/ai")
    @Transactional
    public ResponseEntity<ConversationDto> createAiConversation(@AuthenticationPrincipal UserPrincipal principal) {
        Conversation conv = new Conversation();
        conv.setType("AI");
        conv.setTitle("NexChat AI Assistant");
        conv.setDescription("Context-aware AI conversation powered by Spring AI");
        conv.setCreatedBy(principal.getId());
        conv = conversationRepository.save(conv);
        ConversationMember me = memberRepository.save(new ConversationMember(conv.getId(), principal.getId(), "OWNER"));
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(conv, me, principal.getId()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ConversationDto> getById(@PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
        ConversationMember member = assertMember(id, principal.getId());
        Conversation conv = conversationRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("CONVERSATION_NOT_FOUND", "Conversation not found"));
        return ResponseEntity.ok(toDto(conv, member, principal.getId()));
    }

    @PatchMapping("/{id}/archive")
    @Transactional
    public ResponseEntity<Map<String, Object>> archive(
            @PathVariable UUID id,
            @RequestParam boolean archived,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        ConversationMember member = assertMember(id, principal.getId());
        member.setArchived(archived);
        memberRepository.save(member);
        return ResponseEntity.ok(Map.of("conversationId", id, "archived", archived));
    }

    public ConversationMember assertMember(UUID conversationId, UUID userId) {
        return memberRepository.findByIdConversationIdAndIdUserId(conversationId, userId)
                .orElseThrow(() -> ApiException.forbidden("FORBIDDEN_CONVERSATION", "You do not have access to this conversation"));
    }

    private ConversationDto toDto(Conversation c, ConversationMember me, UUID currentUserId) {
        List<ConversationMember> members = memberRepository.findByIdConversationId(c.getId());
        Set<UUID> userIds = new HashSet<>();
        members.forEach(m -> userIds.add(m.getId().getUserId()));
        Map<UUID, User> usersById = new HashMap<>();
        userRepository.findAllById(userIds).forEach(u -> usersById.put(u.getId(), u));
        return toDtoBatch(c, me, currentUserId, members, usersById);
    }

    private ConversationDto toDtoBatch(Conversation c, ConversationMember me, UUID currentUserId,
                                       List<ConversationMember> members, Map<UUID, User> usersById) {
        List<MemberDto> memberDtos = members.stream().map(m -> {
            User u = usersById.get(m.getId().getUserId());
            if (u == null) return null;
            return new MemberDto(u.getId(), u.getUsername(), u.getDisplayName(), u.getAvatarUrl(),
                    u.isOnline(), u.getLastSeenAt(), m.getRole());
        }).filter(Objects::nonNull).toList();

        String title = c.getTitle();
        if ("DIRECT".equals(c.getType()) && (title == null || title.isBlank())) {
            title = memberDtos.stream()
                    .filter(m -> !m.userId().equals(currentUserId))
                    .map(MemberDto::displayName)
                    .findFirst().orElse("Direct Chat");
        }

        Optional<Message> lastMsg = messageRepository.findFirstByConversationIdOrderByCreatedAtDesc(c.getId());
        String preview = lastMsg.map(m -> m.isDeleted() ? "Message deleted" : m.getContent()).orElse(null);
        if (preview != null && preview.length() > 80) preview = preview.substring(0, 80) + "…";

        Instant since = me.getLastReadAt() != null ? me.getLastReadAt() : Instant.EPOCH;
        long unread = messageRepository.countByConversationIdAndSenderIdNotAndDeletedFalseAndCreatedAtAfter(
                c.getId(), currentUserId, since);

        return new ConversationDto(c.getId(), c.getType(), title, c.getDescription(), c.getAvatarUrl(),
                me.isArchived(), unread, preview, c.getLastMessageAt(), c.getCreatedAt(), memberDtos);
    }

    private String buildDirectKey(UUID a, UUID b) {
        return a.toString().compareTo(b.toString()) < 0 ? a + ":" + b : b + ":" + a;
    }
}
