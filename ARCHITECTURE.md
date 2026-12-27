# NexChat AI — Architecture & Design Document

## 1. High-Level Architecture

NexChat AI uses a **modular monolith** backend with a decoupled **React 19 + TypeScript** SPA frontend, backed by **PostgreSQL** (persistent store), **Redis** (rate limiting, presence, token/session state, caching), and **Spring AI** (LLM integration via environment-configured provider keys).

```mermaid
flowchart LR
    Browser["React 19 SPA (Vite + Tailwind)"]
    Nginx["Nginx Reverse Proxy"]
    API["Spring Boot 3.4 Modular Monolith (Java 21)"]
    WS["WebSocket + STOMP Broker"]
    PG[("PostgreSQL 16 (Flyway)")]
    Redis[("Redis 7 (Cache / Rate Limit / Presence)")]
    AI["Spring AI Provider (OpenAI / Compatible API)"]
    Storage["Private Local / Object Storage"]
    TURN["STUN / TURN Server (WebRTC Media)"]

    Browser -->|HTTPS REST / SSE| Nginx
    Browser -->|WSS STOMP| Nginx
    Nginx --> API
    Nginx --> WS
    API --> PG
    API --> Redis
    API --> AI
    API --> Storage
    Browser <-->|DTLS-SRTP Audio/Video| TURN
```

## 2. Backend Module Structure

`backend/src/main/java/com/nexchat/`

| Package | Responsibility |
|---------|----------------|
| `auth/` | Registration, login, email verification, forgot/reset password, JWT access tokens, rotating refresh tokens with reuse detection, TOTP MFA, logout, session management |
| `users/` | Profiles, avatars, online/offline status, last seen, search, blocking, reporting, admin user management |
| `conversations/` | One-to-one & group conversation creation, membership, pagination, archiving, unread counts |
| `messages/` | Persisted messages, replies, edits, soft deletion, emoji reactions, delivered/read receipts, full-text/LIKE search, STOMP real-time broadcast |
| `groups/` | Group metadata, role updates (owner/admin/member), adding/removing members |
| `attachments/` | Secure upload (size + magic-byte/MIME validation), private storage, short-lived signed download URLs, authorized download streaming |
| `ai/` | Spring AI chat assistant, streaming SSE responses, context-aware memory, summarize, translate, grammar fix, rewrite, reply suggestions, document Q&A, per-user usage & rate limits |
| `calls/` | WebRTC signaling via STOMP (`/app/calls/*`), call history persistence, accept/reject/end lifecycle, STUN/TURN configuration endpoint |
| `notifications/` | Persistent in-app notifications, read state, real-time push via STOMP user queues |
| `moderation/` | User reports, account blocking enforcement, admin review queue |
| `security/` | Spring Security filter chain, JWT filter, STOMP auth channel interceptor, CSRF/CORS config, Redis rate limiter, RBAC, password hashing (BCrypt) |
| `audit/` | Immutable security & administrative audit logging |
| `common/` | Base entities, global exception handling, pagination DTOs, validation helpers, OpenAPI config, health/metrics helpers |

## 3. Security Architecture

- **Passwords**: BCrypt (cost 12); never logged or returned in DTOs.
- **Tokens**: Short-lived JWT access token (`15m` default) + opaque rotating refresh token stored as **SHA-256 hash** in PostgreSQL (`refresh_tokens` table) with family tracking for **reuse detection** (reusing a revoked token revokes the entire token family).
- **Cookies**: Refresh token issued as `HttpOnly`, `Secure` (configurable via env for local HTTP), `SameSite=Strict`/`Lax` cookie.
- **MFA**: Optional RFC 6238 TOTP MFA (`otpauth://` provisioning URI + backup codes).
- **Authorization**: Strict resource-level checks in services (`assertMember`, `assertOwnerOrAdmin`) so users can never access another user's private conversations, messages, attachments, or calls.
- **WebSocket Security**: STOMP `CONNECT` validates JWT; `SUBSCRIBE` verifies conversation membership on `/topic/conversations/{id}` and scopes `/user/queue/*` to the authenticated principal.
- **Rate Limiting**: Redis-backed sliding/fixed window rate limiting for auth, messaging, uploads, and AI endpoints.
- **File Uploads**: Server-side size limit, filename sanitization (UUID storage names), extension allowlist, and content magic-byte verification. No direct static serving of uploads; authorized download uses signed expiring tokens.
- **AI Safety**: API keys exist solely in backend environment variables; internal system prompts are never returned; provider errors/timeouts return safe error responses; all AI outputs are tagged `aiGenerated: true`.

## 4. WebRTC Voice & Video Calling

WebSocket/STOMP is strictly used for **signaling** (`offer`, `answer`, `ice-candidate`, `ring`, `accept`, `reject`, `hangup`). Actual audio/video media flows peer-to-peer (or via TURN relay) using WebRTC `RTCPeerConnection` with DTLS-SRTP encryption.

STUN/TURN servers are configured via environment variables (`WEBRTC_STUN_URLS`, `WEBRTC_TURN_URL`, `WEBRTC_TURN_USERNAME`, `WEBRTC_TURN_CREDENTIAL`). For production NAT traversal, deploy `coturn` with short-lived TURN REST credentials.

## 5. Implementation Roadmap

1. Phase 1: Project setup, architecture, status tracking, Maven/Vite configs
2. Phase 2: Database schema (Flyway migrations), security, and authentication
3. Phase 3: User profiles, RBAC, blocking, reporting, and admin endpoints
4. Phase 4: One-to-one real-time messaging (WebSocket + STOMP + receipts + typing + presence)
5. Phase 5: Group conversations and advanced message features (replies, edits, delete, reactions, search, archive)
6. Phase 6: Spring AI assistant (streaming SSE, summarize, translate, grammar, rewrite, reply suggestions, doc Q&A)
7. Phase 7: Secure file sharing (upload validation, private storage, signed URLs)
8. Phase 8: Voice & video calling (WebRTC signaling + call history)
9. Phase 9: Premium React 19 frontend (all 12 screens, Framer Motion, dark/light themes, responsive layout)
10. Phase 10: Automated backend & frontend tests + security verification
11. Phase 11: Dockerfiles, Docker Compose, Nginx, GitHub Actions CI, monitoring
12. Phase 12: Deployment guide, backup/restore guidance, and production-readiness review
