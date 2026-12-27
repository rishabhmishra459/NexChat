# NexChat AI

A full-stack, real-time AI chatting application built with **Java 21 / Spring Boot 3.4 / Spring AI / PostgreSQL / Redis / WebSocket+STOMP** and **React 19 / TypeScript / Vite / Tailwind CSS / Framer Motion**.

## Quick Start (Docker Compose — Recommended)

Since Maven is not required when running via Docker, this is the fastest way to start the entire stack:

```bash
cp .env.example .env
# Edit .env and set strong values for POSTGRES_PASSWORD, JWT_SECRET (>=64 chars), FILE_SIGNING_SECRET, and optional AI_PROVIDER_API_KEY
docker compose up --build
```

Then open:
- **App UI**: http://localhost
- **Swagger / OpenAPI**: http://localhost/api/v1 (via backend container or expose port 8080 for dev: `/swagger-ui.html`)
- **Health Check**: `/actuator/health`

## Local Development

### Backend
Requires Java 21, Maven 3.9+, PostgreSQL 16, and Redis 7:
```bash
cd backend
mvn spring-boot:run
```

### Frontend
Requires Node.js 20+:
```bash
cd frontend
npm install
npm run dev
```

## Testing

```bash
# Backend unit tests
cd backend && mvn test

# Frontend typecheck, unit tests & production build
cd frontend && npm run lint && npm test && npm run build
```

## Database Migrations & Backups

- Flyway runs automatically on startup from `backend/src/main/resources/db/migration/`.
- **Backup PostgreSQL**:
  ```bash
  docker compose exec -T postgres pg_dump -U nexchat nexchat | gzip > nexchat_backup_$(date +%F).sql.gz
  ```
- **Restore PostgreSQL**:
  ```bash
  gunzip -c nexchat_backup_YYYY-MM-DD.sql.gz | docker compose exec -T postgres psql -U nexchat nexchat
  ```

## WebRTC Voice & Video Calling (STUN / TURN)

WebSocket/STOMP (`/app/calls.signal` & `/user/queue/calls`) is used **only for signaling** (`offer`, `answer`, `ice-candidate`). Actual audio/video media streams peer-to-peer (or via TURN relay) using DTLS-SRTP.
Configure NAT traversal via `.env`:
- `WEBRTC_STUN_URLS` (default: `stun:stun.l.google.com:19302`)
- `WEBRTC_TURN_URL`, `WEBRTC_TURN_USERNAME`, `WEBRTC_TURN_CREDENTIAL` (recommended: self-host `coturn`)

## Security Highlights

- BCrypt (cost 12) password hashing
- Short-lived HS512 JWT access tokens + rotating refresh tokens stored as SHA-256 hashes with **reuse detection**
- `HttpOnly`, `SameSite`, configurable `Secure` refresh token cookies
- Optional RFC 6238 TOTP MFA & active session management/revocation
- Redis-backed rate limiting (auth, messaging, AI endpoints)
- Resource-level authorization on conversations, messages, attachments, and calls
- STOMP `CONNECT` JWT auth & `SUBSCRIBE` conversation membership check
- Apache Tika magic-byte MIME validation & HMAC-signed expiring download URLs for private uploads
- Audit logging & admin moderation dashboard
