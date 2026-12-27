package com.nexchat.auth;

import com.nexchat.auth.AuthDtos.*;
import com.nexchat.security.RateLimitService;
import com.nexchat.security.UserPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final String REFRESH_COOKIE = "nexchat_refresh";

    private final AuthService authService;
    private final RateLimitService rateLimitService;
    private final boolean cookieSecure;
    private final String cookieSameSite;
    private final long refreshExpirationDays;

    public AuthController(
            AuthService authService,
            RateLimitService rateLimitService,
            @Value("${nexchat.jwt.cookie-secure:false}") boolean cookieSecure,
            @Value("${nexchat.jwt.cookie-same-site:Lax}") String cookieSameSite,
            @Value("${nexchat.jwt.refresh-expiration-days:7}") long refreshExpirationDays
    ) {
        this.authService = authService;
        this.rateLimitService = rateLimitService;
        this.cookieSecure = cookieSecure;
        this.cookieSameSite = cookieSameSite;
        this.refreshExpirationDays = refreshExpirationDays;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(
            @Valid @RequestBody RegisterRequest req,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        rateLimitService.checkLimit("auth:register:" + clientIp(request), 10, Duration.ofMinutes(15));
        AuthService.IssuedTokens issued = authService.register(req, request.getHeader("User-Agent"), clientIp(request));
        addRefreshCookie(response, issued.rawRefreshToken());
        return ResponseEntity.status(HttpStatus.CREATED).body(issued.response());
    }

    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(
            @Valid @RequestBody LoginRequest req,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        rateLimitService.checkLimit("auth:login:" + clientIp(request), 20, Duration.ofMinutes(5));
        AuthService.IssuedTokens issued = authService.login(req, request.getHeader("User-Agent"), clientIp(request));
        addRefreshCookie(response, issued.rawRefreshToken());
        return ResponseEntity.ok(issued.response());
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        AuthService.IssuedTokens issued = authService.refresh(refreshToken, request.getHeader("User-Agent"), clientIp(request));
        addRefreshCookie(response, issued.rawRefreshToken());
        return ResponseEntity.ok(issued.response());
    }

    @PostMapping("/logout")
    public ResponseEntity<Map<String, String>> logout(
            @CookieValue(name = REFRESH_COOKIE, required = false) String refreshToken,
            @AuthenticationPrincipal UserPrincipal principal,
            HttpServletRequest request,
            HttpServletResponse response
    ) {
        authService.logout(refreshToken, principal != null ? principal.getId() : null, clientIp(request));
        clearRefreshCookie(response);
        return ResponseEntity.ok(Map.of("message", "Logged out successfully"));
    }

    @PostMapping("/verify-email")
    public ResponseEntity<Map<String, String>> verifyEmail(@Valid @RequestBody VerifyEmailRequest req) {
        authService.verifyEmail(req.token());
        return ResponseEntity.ok(Map.of("message", "Email verified successfully"));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<Map<String, String>> forgotPassword(
            @Valid @RequestBody ForgotPasswordRequest req,
            HttpServletRequest request
    ) {
        rateLimitService.checkLimit("auth:forgot:" + clientIp(request), 5, Duration.ofMinutes(15));
        authService.forgotPassword(req.email(), clientIp(request));
        return ResponseEntity.ok(Map.of("message", "If an account exists with that email, a reset link has been sent"));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Map<String, String>> resetPassword(
            @Valid @RequestBody ResetPasswordRequest req,
            HttpServletRequest request
    ) {
        authService.resetPassword(req.token(), req.newPassword(), clientIp(request));
        return ResponseEntity.ok(Map.of("message", "Password reset successfully"));
    }

    @GetMapping("/me")
    public ResponseEntity<AuthUserDto> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.getCurrentUser(principal.getId()));
    }

    @PostMapping("/mfa/setup")
    public ResponseEntity<MfaSetupResponse> setupMfa(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.setupMfa(principal.getId()));
    }

    @PostMapping("/mfa/enable")
    public ResponseEntity<Map<String, String>> enableMfa(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MfaVerifyRequest req,
            HttpServletRequest request
    ) {
        authService.enableMfa(principal.getId(), req.code(), clientIp(request));
        return ResponseEntity.ok(Map.of("message", "MFA enabled"));
    }

    @PostMapping("/mfa/disable")
    public ResponseEntity<Map<String, String>> disableMfa(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody MfaVerifyRequest req,
            HttpServletRequest request
    ) {
        authService.disableMfa(principal.getId(), req.code(), clientIp(request));
        return ResponseEntity.ok(Map.of("message", "MFA disabled"));
    }

    @GetMapping("/sessions")
    public ResponseEntity<List<SessionDto>> sessions(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(authService.listSessions(principal.getId()));
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Map<String, String>> revokeSession(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID sessionId,
            HttpServletRequest request
    ) {
        authService.revokeSession(principal.getId(), sessionId, clientIp(request));
        return ResponseEntity.ok(Map.of("message", "Session revoked"));
    }

    private void addRefreshCookie(HttpServletResponse response, String token) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, token)
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/v1/auth")
                .maxAge(Duration.ofDays(refreshExpirationDays))
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private void clearRefreshCookie(HttpServletResponse response) {
        ResponseCookie cookie = ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite(cookieSameSite)
                .path("/api/v1/auth")
                .maxAge(0)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        return (forwarded != null && !forwarded.isBlank())
                ? forwarded.split(",")[0].trim()
                : request.getRemoteAddr();
    }
}
