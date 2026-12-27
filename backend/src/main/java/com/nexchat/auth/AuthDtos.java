package com.nexchat.auth;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public class AuthDtos {

    public record RegisterRequest(
            @NotBlank @Size(min = 3, max = 50)
            @Pattern(regexp = "^[a-zA-Z0-9_.-]+$", message = "Username may only contain letters, numbers, _, ., -")
            String username,
            @NotBlank @Email @Size(max = 255)
            String email,
            @NotBlank @Size(min = 8, max = 128)
            String password,
            @NotBlank @Size(min = 2, max = 100)
            String displayName
    ) {}

    public record LoginRequest(
            @NotBlank String email,
            @NotBlank String password,
            String mfaCode
    ) {}

    public record ForgotPasswordRequest(
            @NotBlank @Email String email
    ) {}

    public record ResetPasswordRequest(
            @NotBlank String token,
            @NotBlank @Size(min = 8, max = 128) String newPassword
    ) {}

    public record VerifyEmailRequest(
            @NotBlank String token
    ) {}

    public record MfaVerifyRequest(
            @NotBlank @Pattern(regexp = "\\d{6}", message = "MFA code must be 6 digits") String code
    ) {}

    public record AuthUserDto(
            UUID id,
            String username,
            String email,
            String displayName,
            String bio,
            String avatarUrl,
            boolean emailVerified,
            boolean mfaEnabled,
            String themePreference,
            List<String> roles
    ) {}

    public record AuthResponse(
            String accessToken,
            String tokenType,
            long expiresIn,
            AuthUserDto user
    ) {}

    public record MfaSetupResponse(
            String secret,
            String otpAuthUri
    ) {}

    public record SessionDto(
            UUID id,
            String userAgent,
            String ipAddress,
            Instant createdAt,
            Instant lastUsedAt,
            Instant expiresAt
    ) {}
}
