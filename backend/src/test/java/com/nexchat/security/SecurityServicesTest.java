package com.nexchat.security;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SecurityServicesTest {

    @Test
    void jwtGeneratesAndValidatesToken() {
        String secret = "test-jwt-secret-key-that-is-at-least-64-bytes-long-for-hs512-signing-algorithm!";
        JwtService jwt = new JwtService(secret, 15);
        UUID userId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();

        String token = jwt.generateAccessToken(userId, "user@nexchat.ai", "rishabh", List.of("ROLE_USER"), sessionId);
        assertTrue(jwt.isValid(token));
        assertEquals(userId, jwt.extractUserId(token));
        assertEquals(sessionId, jwt.extractSessionId(token));
        assertFalse(jwt.isValid(token + "tampered"));
    }

    @Test
    void jwtRejectsShortSecret() {
        assertThrows(IllegalArgumentException.class, () -> new JwtService("too-short", 15));
    }

    @Test
    void totpGeneratesAndVerifiesSixDigitCode() {
        TotpService totp = new TotpService();
        String secret = totp.generateSecret();
        long step = java.time.Instant.now().getEpochSecond() / 30;
        String code = totp.generateCode(secret, step);
        assertEquals(6, code.length());
        assertTrue(totp.verifyCode(secret, code));
        assertFalse(totp.verifyCode(secret, "000000".equals(code) ? "111111" : "000000"));
    }
}
