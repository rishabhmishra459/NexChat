package com.nexchat.groups;

import com.nexchat.common.exception.ApiException;
import com.nexchat.conversations.Conversation;
import com.nexchat.conversations.ConversationMember;
import com.nexchat.conversations.ConversationMemberRepository;
import com.nexchat.conversations.ConversationRepository;
import com.nexchat.security.UserPrincipal;
import com.nexchat.users.UserRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/groups/{conversationId}")
public class GroupController {

    private final ConversationRepository conversationRepository;
    private final ConversationMemberRepository memberRepository;
    private final UserRepository userRepository;

    public GroupController(ConversationRepository conversationRepository,
                           ConversationMemberRepository memberRepository,
                           UserRepository userRepository) {
        this.conversationRepository = conversationRepository;
        this.memberRepository = memberRepository;
        this.userRepository = userRepository;
    }

    public record UpdateGroupRequest(@Size(min = 2, max = 150) String title, @Size(max = 500) String description) {}
    public record AddMemberRequest(@NotNull UUID userId) {}

    @PatchMapping
    @Transactional
    public ResponseEntity<Map<String, Object>> updateGroup(
            @PathVariable UUID conversationId,
            @Valid @RequestBody UpdateGroupRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        Conversation conv = assertGroupAdmin(conversationId, principal.getId());
        if (req.title() != null && !req.title().isBlank()) conv.setTitle(req.title().trim());
        if (req.description() != null) conv.setDescription(req.description().trim());
        conversationRepository.save(conv);
        return ResponseEntity.ok(Map.of("id", conv.getId(), "title", conv.getTitle(), "description", conv.getDescription() == null ? "" : conv.getDescription()));
    }

    @PostMapping("/members")
    @Transactional
    public ResponseEntity<Map<String, String>> addMember(
            @PathVariable UUID conversationId,
            @Valid @RequestBody AddMemberRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        assertGroupAdmin(conversationId, principal.getId());
        if (!userRepository.existsById(req.userId())) {
            throw ApiException.notFound("USER_NOT_FOUND", "User not found");
        }
        if (!memberRepository.existsByIdConversationIdAndIdUserId(conversationId, req.userId())) {
            memberRepository.save(new ConversationMember(conversationId, req.userId(), "MEMBER"));
        }
        return ResponseEntity.ok(Map.of("message", "Member added"));
    }

    @DeleteMapping("/members/{userId}")
    @Transactional
    public ResponseEntity<Map<String, String>> removeMember(
            @PathVariable UUID conversationId,
            @PathVariable UUID userId,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (!principal.getId().equals(userId)) {
            assertGroupAdmin(conversationId, principal.getId());
        }
        memberRepository.deleteById(new ConversationMember.MemberId(conversationId, userId));
        return ResponseEntity.ok(Map.of("message", "Member removed"));
    }

    private Conversation assertGroupAdmin(UUID conversationId, UUID userId) {
        Conversation conv = conversationRepository.findById(conversationId)
                .orElseThrow(() -> ApiException.notFound("CONVERSATION_NOT_FOUND", "Conversation not found"));
        if (!"GROUP".equals(conv.getType())) {
            throw ApiException.badRequest("NOT_A_GROUP", "Conversation is not a group");
        }
        ConversationMember member = memberRepository.findByIdConversationIdAndIdUserId(conversationId, userId)
                .orElseThrow(() -> ApiException.forbidden("FORBIDDEN", "Not a group member"));
        if (!"OWNER".equals(member.getRole()) && !"ADMIN".equals(member.getRole())) {
            throw ApiException.forbidden("FORBIDDEN", "Group admin privileges required");
        }
        return conv;
    }
}
