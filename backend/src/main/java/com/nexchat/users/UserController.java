package com.nexchat.users;

import com.nexchat.audit.AuditService;
import com.nexchat.common.dto.PageResponse;
import com.nexchat.common.exception.ApiException;
import com.nexchat.security.UserPrincipal;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/users")
public class UserController {

    private final UserRepository userRepository;
    private final UserBlockRepository blockRepository;
    private final AuditService auditService;

    public UserController(UserRepository userRepository, UserBlockRepository blockRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.blockRepository = blockRepository;
        this.auditService = auditService;
    }

    public record UserSummaryDto(
            UUID id, String username, String displayName, String bio,
            String avatarUrl, boolean online, Instant lastSeenAt, boolean blocked
    ) {}

    public record UpdateProfileRequest(
            @Size(min = 2, max = 100) String displayName,
            @Size(max = 500) String bio,
            @Size(max = 500) String avatarUrl,
            @Size(max = 16) String themePreference
    ) {}

    @GetMapping("/search")
    public ResponseEntity<PageResponse<UserSummaryDto>> search(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        Page<User> results = userRepository.searchUsers(q.trim(), PageRequest.of(page, Math.min(size, 50)));
        List<UserSummaryDto> items = results.getContent().stream()
                .filter(u -> !u.getId().equals(principal.getId()))
                .map(u -> toSummary(u, blockRepository.existsByIdBlockerIdAndIdBlockedId(principal.getId(), u.getId())))
                .toList();
        return ResponseEntity.ok(new PageResponse<>(items, results.getNumber(), results.getSize(),
                results.getTotalElements(), results.getTotalPages(), results.hasNext()));
    }

    @GetMapping("/{id}")
    public ResponseEntity<UserSummaryDto> getById(@PathVariable UUID id, @AuthenticationPrincipal UserPrincipal principal) {
        User user = userRepository.findById(id)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        boolean blocked = blockRepository.existsByIdBlockerIdAndIdBlockedId(principal.getId(), id);
        return ResponseEntity.ok(toSummary(user, blocked));
    }

    @PatchMapping("/me")
    @Transactional
    public ResponseEntity<UserSummaryDto> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest req
    ) {
        User user = userRepository.findById(principal.getId())
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        if (req.displayName() != null && !req.displayName().isBlank()) user.setDisplayName(req.displayName().trim());
        if (req.bio() != null) user.setBio(req.bio().trim());
        if (req.avatarUrl() != null) user.setAvatarUrl(req.avatarUrl().trim());
        if (req.themePreference() != null && (req.themePreference().equals("dark") || req.themePreference().equals("light"))) {
            user.setThemePreference(req.themePreference());
        }
        user = userRepository.save(user);
        return ResponseEntity.ok(toSummary(user, false));
    }

    @PostMapping("/{id}/block")
    @Transactional
    public ResponseEntity<Map<String, String>> blockUser(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        if (principal.getId().equals(id)) {
            throw ApiException.badRequest("INVALID_BLOCK", "You cannot block yourself");
        }
        if (!userRepository.existsById(id)) {
            throw ApiException.notFound("USER_NOT_FOUND", "User not found");
        }
        if (!blockRepository.existsByIdBlockerIdAndIdBlockedId(principal.getId(), id)) {
            blockRepository.save(new UserBlock(principal.getId(), id));
            auditService.log(principal.getId(), "USER_BLOCK", "USER", id.toString(), null, null, true);
        }
        return ResponseEntity.ok(Map.of("message", "User blocked"));
    }

    @DeleteMapping("/{id}/block")
    @Transactional
    public ResponseEntity<Map<String, String>> unblockUser(
            @PathVariable UUID id,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        blockRepository.deleteById(new UserBlock.UserBlockId(principal.getId(), id));
        auditService.log(principal.getId(), "USER_UNBLOCK", "USER", id.toString(), null, null, true);
        return ResponseEntity.ok(Map.of("message", "User unblocked"));
    }

    @GetMapping("/me/blocked")
    public ResponseEntity<List<UserSummaryDto>> blockedUsers(@AuthenticationPrincipal UserPrincipal principal) {
        List<UUID> ids = blockRepository.findByIdBlockerId(principal.getId()).stream()
                .map(b -> b.getId().getBlockedId()).toList();
        List<UserSummaryDto> users = userRepository.findAllById(ids).stream()
                .map(u -> toSummary(u, true)).toList();
        return ResponseEntity.ok(users);
    }

    private UserSummaryDto toSummary(User u, boolean blocked) {
        return new UserSummaryDto(u.getId(), u.getUsername(), u.getDisplayName(), u.getBio(),
                u.getAvatarUrl(), u.isOnline(), u.getLastSeenAt(), blocked);
    }
}
