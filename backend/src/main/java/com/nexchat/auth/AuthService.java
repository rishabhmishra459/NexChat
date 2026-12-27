package com.nexchat.auth;

import com.nexchat.audit.AuditService;
import com.nexchat.auth.AuthDtos.*;
import com.nexchat.common.exception.ApiException;
import com.nexchat.security.JwtService;
import com.nexchat.security.TotpService;
import com.nexchat.users.Role;
import com.nexchat.users.RoleRepository;
import com.nexchat.users.User;
import com.nexchat.users.UserRepository;
import jakarta.transaction.Transactional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final UserSessionRepository sessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TotpService totpService;
    private final EmailService emailService;
    private final AuditService auditService;
    private final long refreshExpirationDays;
    private final SecureRandom secureRandom = new SecureRandom();

    public AuthService(
            UserRepository userRepository,
            RoleRepository roleRepository,
            UserSessionRepository sessionRepository,
            RefreshTokenRepository refreshTokenRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            TotpService totpService,
            EmailService emailService,
            AuditService auditService,
            @Value("${nexchat.jwt.refresh-expiration-days:7}") long refreshExpirationDays
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.sessionRepository = sessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.totpService = totpService;
        this.emailService = emailService;
        this.auditService = auditService;
        this.refreshExpirationDays = refreshExpirationDays;
    }

    public record IssuedTokens(AuthResponse response, String rawRefreshToken) {}

    @Transactional
    public IssuedTokens register(RegisterRequest req, String userAgent, String ip) {
        if (userRepository.existsByEmailIgnoreCase(req.email())) {
            throw ApiException.conflict("EMAIL_EXISTS", "An account with this email already exists");
        }
        if (userRepository.existsByUsernameIgnoreCase(req.username())) {
            throw ApiException.conflict("USERNAME_EXISTS", "Username is already taken");
        }

        Role userRole = roleRepository.findByName("ROLE_USER")
                .orElseGet(() -> roleRepository.save(new Role("ROLE_USER", "Standard user")));

        User user = new User();
        user.setUsername(req.username().trim());
        user.setEmail(req.email().trim().toLowerCase());
        user.setPasswordHash(passwordEncoder.encode(req.password()));
        user.setDisplayName(req.displayName().trim());
        user.setEmailVerificationToken(generateOpaqueToken());
        user.getRoles().add(userRole);
        user = userRepository.save(user);

        emailService.sendVerificationEmail(user.getEmail(), user.getEmailVerificationToken());
        auditService.log(user.getId(), "AUTH_REGISTER", "USER", user.getId().toString(), ip, null, true);

        return issueSessionAndTokens(user, userAgent, ip, null);
    }

    @Transactional
    public IssuedTokens login(LoginRequest req, String userAgent, String ip) {
        User user = userRepository.findByEmailIgnoreCase(req.email().trim())
                .or(() -> userRepository.findByUsernameIgnoreCase(req.email().trim()))
                .orElseThrow(() -> {
                    auditService.log(null, "AUTH_LOGIN_FAILED", "USER", req.email(), ip, "Unknown user", false);
                    return ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");
                });

        if (!passwordEncoder.matches(req.password(), user.getPasswordHash())) {
            auditService.log(user.getId(), "AUTH_LOGIN_FAILED", "USER", user.getId().toString(), ip, "Bad password", false);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Invalid email or password");
        }

        if (!user.isActive() || user.isBlockedByAdmin()) {
            auditService.log(user.getId(), "AUTH_LOGIN_BLOCKED", "USER", user.getId().toString(), ip, "Account disabled", false);
            throw ApiException.forbidden("ACCOUNT_BLOCKED", "Your account has been suspended");
        }

        if (user.isMfaEnabled()) {
            if (req.mfaCode() == null || req.mfaCode().isBlank()) {
                throw ApiException.unauthorized("MFA_REQUIRED", "TOTP verification code is required");
            }
            if (!totpService.verifyCode(user.getMfaSecret(), req.mfaCode().trim())) {
                auditService.log(user.getId(), "AUTH_MFA_FAILED", "USER", user.getId().toString(), ip, null, false);
                throw ApiException.unauthorized("MFA_INVALID", "Invalid MFA verification code");
            }
        }

        user.setOnline(true);
        user.setLastSeenAt(Instant.now());
        userRepository.save(user);

        auditService.log(user.getId(), "AUTH_LOGIN", "USER", user.getId().toString(), ip, null, true);
        return issueSessionAndTokens(user, userAgent, ip, null);
    }

    @Transactional
    public IssuedTokens refresh(String rawRefreshToken, String userAgent, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw ApiException.unauthorized("REFRESH_MISSING", "Refresh token is required");
        }

        String hash = sha256(rawRefreshToken);
        RefreshToken existing = refreshTokenRepository.findByTokenHash(hash)
                .orElseThrow(() -> ApiException.unauthorized("REFRESH_INVALID", "Invalid refresh token"));

        // Reuse detection: if a previously revoked token is reused, revoke the entire family!
        if (existing.isRevoked()) {
            refreshTokenRepository.revokeFamily(existing.getFamilyId());
            auditService.log(existing.getUserId(), "AUTH_REFRESH_REUSE_DETECTED", "SESSION",
                    existing.getSessionId().toString(), ip, "Revoked token family " + existing.getFamilyId(), false);
            throw ApiException.unauthorized("REFRESH_REUSED", "Session compromised. Please log in again.");
        }

        if (existing.getExpiresAt().isBefore(Instant.now())) {
            existing.setRevoked(true);
            refreshTokenRepository.save(existing);
            throw ApiException.unauthorized("REFRESH_EXPIRED", "Refresh token expired");
        }

        User user = userRepository.findById(existing.getUserId())
                .orElseThrow(() -> ApiException.unauthorized("USER_NOT_FOUND", "User no longer exists"));
        if (!user.isActive() || user.isBlockedByAdmin()) {
            throw ApiException.forbidden("ACCOUNT_BLOCKED", "Account suspended");
        }

        UserSession session = sessionRepository.findById(existing.getSessionId())
                .orElseThrow(() -> ApiException.unauthorized("SESSION_NOT_FOUND", "Session not found"));
        if (session.isRevoked()) {
            throw ApiException.unauthorized("SESSION_REVOKED", "Session has been revoked");
        }

        session.setLastUsedAt(Instant.now());
        session.setExpiresAt(Instant.now().plus(refreshExpirationDays, ChronoUnit.DAYS));
        sessionRepository.save(session);

        String newRawRefresh = generateOpaqueToken();
        RefreshToken next = new RefreshToken(
                user.getId(),
                session.getId(),
                sha256(newRawRefresh),
                existing.getFamilyId(),
                Instant.now().plus(refreshExpirationDays, ChronoUnit.DAYS)
        );
        next = refreshTokenRepository.save(next);

        existing.setRevoked(true);
        existing.setReplacedBy(next.getId());
        refreshTokenRepository.save(existing);

        List<String> roles = user.getRoles().stream().map(Role::getName).toList();
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getUsername(), roles, session.getId());
        return new IssuedTokens(
                new AuthResponse(accessToken, "Bearer", jwtService.getAccessExpirationSeconds(), toDto(user)),
                newRawRefresh
        );
    }

    @Transactional
    public void logout(String rawRefreshToken, UUID userId, String ip) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenRepository.findByTokenHash(sha256(rawRefreshToken)).ifPresent(rt -> {
                refreshTokenRepository.revokeFamily(rt.getFamilyId());
                sessionRepository.findById(rt.getSessionId()).ifPresent(s -> {
                    s.setRevoked(true);
                    sessionRepository.save(s);
                });
            });
        }
        if (userId != null) {
            userRepository.findById(userId).ifPresent(u -> {
                u.setOnline(false);
                u.setLastSeenAt(Instant.now());
                userRepository.save(u);
            });
            auditService.log(userId, "AUTH_LOGOUT", "USER", userId.toString(), ip, null, true);
        }
    }

    @Transactional
    public void verifyEmail(String token) {
        User user = userRepository.findByEmailVerificationToken(token)
                .orElseThrow(() -> ApiException.badRequest("INVALID_TOKEN", "Invalid or expired verification token"));
        user.setEmailVerified(true);
        user.setEmailVerificationToken(null);
        userRepository.save(user);
    }

    @Transactional
    public void forgotPassword(String email, String ip) {
        userRepository.findByEmailIgnoreCase(email.trim()).ifPresent(user -> {
            String token = generateOpaqueToken();
            user.setPasswordResetToken(token);
            user.setPasswordResetExpires(Instant.now().plus(1, ChronoUnit.HOURS));
            userRepository.save(user);
            emailService.sendPasswordResetEmail(user.getEmail(), token);
            auditService.log(user.getId(), "AUTH_PASSWORD_RESET_REQUEST", "USER", user.getId().toString(), ip, null, true);
        });
    }

    @Transactional
    public void resetPassword(String token, String newPassword, String ip) {
        User user = userRepository.findByPasswordResetToken(token)
                .orElseThrow(() -> ApiException.badRequest("INVALID_TOKEN", "Invalid or expired reset token"));
        if (user.getPasswordResetExpires() == null || user.getPasswordResetExpires().isBefore(Instant.now())) {
            throw ApiException.badRequest("TOKEN_EXPIRED", "Password reset token has expired");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setPasswordResetToken(null);
        user.setPasswordResetExpires(null);
        userRepository.save(user);
        refreshTokenRepository.revokeAllByUserId(user.getId());
        auditService.log(user.getId(), "AUTH_PASSWORD_RESET_COMPLETE", "USER", user.getId().toString(), ip, null, true);
    }

    @Transactional
    public MfaSetupResponse setupMfa(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        String secret = totpService.generateSecret();
        user.setMfaSecret(secret);
        user.setMfaEnabled(false);
        userRepository.save(user);
        return new MfaSetupResponse(secret, totpService.buildOtpAuthUri("NexChatAI", user.getEmail(), secret));
    }

    @Transactional
    public void enableMfa(UUID userId, String code, String ip) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        if (user.getMfaSecret() == null || !totpService.verifyCode(user.getMfaSecret(), code)) {
            throw ApiException.badRequest("MFA_INVALID", "Invalid verification code");
        }
        user.setMfaEnabled(true);
        userRepository.save(user);
        auditService.log(userId, "AUTH_MFA_ENABLED", "USER", userId.toString(), ip, null, true);
    }

    @Transactional
    public void disableMfa(UUID userId, String code, String ip) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        if (user.isMfaEnabled() && !totpService.verifyCode(user.getMfaSecret(), code)) {
            throw ApiException.badRequest("MFA_INVALID", "Invalid verification code");
        }
        user.setMfaEnabled(false);
        user.setMfaSecret(null);
        userRepository.save(user);
        auditService.log(userId, "AUTH_MFA_DISABLED", "USER", userId.toString(), ip, null, true);
    }

    public List<SessionDto> listSessions(UUID userId) {
        return sessionRepository.findByUserIdAndRevokedFalseOrderByLastUsedAtDesc(userId)
                .stream()
                .map(s -> new SessionDto(s.getId(), s.getUserAgent(), s.getIpAddress(),
                        s.getCreatedAt(), s.getLastUsedAt(), s.getExpiresAt()))
                .toList();
    }

    @Transactional
    public void revokeSession(UUID userId, UUID sessionId, String ip) {
        UserSession session = sessionRepository.findById(sessionId)
                .orElseThrow(() -> ApiException.notFound("SESSION_NOT_FOUND", "Session not found"));
        if (!session.getUserId().equals(userId)) {
            throw ApiException.forbidden("FORBIDDEN", "Cannot revoke another user's session");
        }
        session.setRevoked(true);
        sessionRepository.save(session);
        refreshTokenRepository.revokeBySessionId(sessionId);
        auditService.log(userId, "AUTH_SESSION_REVOKED", "SESSION", sessionId.toString(), ip, null, true);
    }

    public AuthUserDto getCurrentUser(UUID userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiException.notFound("USER_NOT_FOUND", "User not found"));
        return toDto(user);
    }

    private IssuedTokens issueSessionAndTokens(User user, String userAgent, String ip, UUID existingFamilyId) {
        Instant expiresAt = Instant.now().plus(refreshExpirationDays, ChronoUnit.DAYS);
        UserSession session = sessionRepository.save(new UserSession(user.getId(), userAgent, ip, expiresAt));
        String rawRefresh = generateOpaqueToken();
        UUID familyId = existingFamilyId != null ? existingFamilyId : UUID.randomUUID();
        refreshTokenRepository.save(new RefreshToken(user.getId(), session.getId(), sha256(rawRefresh), familyId, expiresAt));

        List<String> roles = user.getRoles().stream().map(Role::getName).toList();
        String accessToken = jwtService.generateAccessToken(user.getId(), user.getEmail(), user.getUsername(), roles, session.getId());
        return new IssuedTokens(
                new AuthResponse(accessToken, "Bearer", jwtService.getAccessExpirationSeconds(), toDto(user)),
                rawRefresh
        );
    }

    public AuthUserDto toDto(User user) {
        return new AuthUserDto(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                user.getDisplayName(),
                user.getBio(),
                user.getAvatarUrl(),
                user.isEmailVerified(),
                user.isMfaEnabled(),
                user.getThemePreference(),
                user.getRoles().stream().map(Role::getName).toList()
        );
    }

    private String generateOpaqueToken() {
        byte[] bytes = new byte[48];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
