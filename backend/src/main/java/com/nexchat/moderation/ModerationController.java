package com.nexchat.moderation;

import com.nexchat.audit.AuditLog;
import com.nexchat.audit.AuditLogRepository;
import com.nexchat.audit.AuditService;
import com.nexchat.common.dto.PageResponse;
import com.nexchat.common.exception.ApiException;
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
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class ModerationController {

    private final ReportRepository reportRepository;
    private final UserRepository userRepository;
    private final AuditLogRepository auditLogRepository;
    private final AuditService auditService;

    public ModerationController(ReportRepository reportRepository, UserRepository userRepository,
                                AuditLogRepository auditLogRepository, AuditService auditService) {
        this.reportRepository = reportRepository;
        this.userRepository = userRepository;
        this.auditLogRepository = auditLogRepository;
        this.auditService = auditService;
    }

    public record CreateReportRequest(
            UUID reportedUserId,
            UUID messageId,
            @NotBlank @Size(max = 100) String reason,
            @Size(max = 1000) String details
    ) {}

    public record AdminUserDto(
            UUID id, String username, String email, String displayName,
            boolean active, boolean blockedByAdmin, boolean mfaEnabled,
            boolean emailVerified, List<String> roles, Instant createdAt
    ) {}

    @PostMapping("/reports")
    public ResponseEntity<Report> createReport(
            @Valid @RequestBody CreateReportRequest req,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        Report saved = reportRepository.save(new Report(
                principal.getId(), req.reportedUserId(), req.messageId(), req.reason(), req.details()));
        auditService.log(principal.getId(), "REPORT_CREATED", "REPORT", saved.getId().toString(), null, req.reason(), true);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/admin/overview")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Map<String, Object>> overview() {
        return ResponseEntity.ok(Map.of(
                "totalUsers", userRepository.count(),
                "openReports", reportRepository.countByStatus("OPEN"),
                "auditEvents", auditLogRepository.count()
        ));
    }

    @GetMapping("/admin/users")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<AdminUserDto>> listUsers(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<User> users = userRepository.findAll(PageRequest.of(page, Math.min(size, 100)));
        List<AdminUserDto> items = users.getContent().stream().map(u -> new AdminUserDto(
                u.getId(), u.getUsername(), u.getEmail(), u.getDisplayName(),
                u.isActive(), u.isBlockedByAdmin(), u.isMfaEnabled(), u.isEmailVerified(),
                u.getRoles().stream().map(r -> r.getName()).toList(), u.getCreatedAt()
        )).toList();
        return ResponseEntity.ok(new PageResponse<>(items, users.getNumber(), users.getSize(),
                users.getTotalElements(), users.getTotalPages(), users.hasNext()));
    }

    @PatchMapping("/admin/users/{userId}/block")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<Map<String, Object>> setUserBlock(
            @PathVariable UUID userId,
            @RequestParam boolean blocked,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        user.setBlockedByAdmin(blocked);
        userRepository.save(user);
        auditService.log(principal.getId(), blocked ? "ADMIN_BLOCK_USER" : "ADMIN_UNBLOCK_USER",
                "USER", userId.toString(), null, null, true);
        return ResponseEntity.ok(Map.of("userId", userId, "blockedByAdmin", blocked));
    }

    @GetMapping("/admin/reports")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<Report>> listReports(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        Page<Report> reports = reportRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(page, Math.min(size, 100)));
        return ResponseEntity.ok(new PageResponse<>(reports.getContent(), reports.getNumber(), reports.getSize(),
                reports.getTotalElements(), reports.getTotalPages(), reports.hasNext()));
    }

    @PatchMapping("/admin/reports/{reportId}")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    public ResponseEntity<Report> resolveReport(
            @PathVariable UUID reportId,
            @RequestParam String status,
            @AuthenticationPrincipal UserPrincipal principal
    ) {
        Report report = reportRepository.findById(reportId)
                .orElseThrow(() -> ApiException.notFound("REPORT_NOT_FOUND", "Report not found"));
        report.setStatus(status.toUpperCase());
        report.setReviewedBy(principal.getId());
        report.setReviewedAt(Instant.now());
        report = reportRepository.save(report);
        auditService.log(principal.getId(), "ADMIN_REVIEW_REPORT", "REPORT", reportId.toString(), null, status, true);
        return ResponseEntity.ok(report);
    }

    @GetMapping("/admin/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<AuditLog>> auditLogs(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size
    ) {
        Page<AuditLog> logs = auditLogRepository.findAllByOrderByCreatedAtDesc(PageRequest.of(page, Math.min(size, 100)));
        return ResponseEntity.ok(new PageResponse<>(logs.getContent(), logs.getNumber(), logs.getSize(),
                logs.getTotalElements(), logs.getTotalPages(), logs.hasNext()));
    }
}
