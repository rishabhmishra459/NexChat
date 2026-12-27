-- ============================================================
-- NexChat AI — V1 Initial PostgreSQL Schema
-- ============================================================

CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- Roles & Permissions
CREATE TABLE roles (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(50) NOT NULL UNIQUE,
    description VARCHAR(255)
);

CREATE TABLE permissions (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    code        VARCHAR(100) NOT NULL UNIQUE,
    description VARCHAR(255)
);

CREATE TABLE role_permissions (
    role_id       UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    permission_id UUID NOT NULL REFERENCES permissions(id) ON DELETE CASCADE,
    PRIMARY KEY (role_id, permission_id)
);

-- Users
CREATE TABLE users (
    id                       UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    username                 VARCHAR(50)  NOT NULL UNIQUE,
    email                    VARCHAR(255) NOT NULL UNIQUE,
    password_hash            VARCHAR(255) NOT NULL,
    display_name             VARCHAR(100) NOT NULL,
    bio                      VARCHAR(500),
    avatar_url               VARCHAR(500),
    email_verified           BOOLEAN      NOT NULL DEFAULT FALSE,
    email_verification_token VARCHAR(128),
    password_reset_token     VARCHAR(128),
    password_reset_expires   TIMESTAMPTZ,
    mfa_enabled              BOOLEAN      NOT NULL DEFAULT FALSE,
    mfa_secret               VARCHAR(128),
    active                   BOOLEAN      NOT NULL DEFAULT TRUE,
    blocked_by_admin         BOOLEAN      NOT NULL DEFAULT FALSE,
    online                   BOOLEAN      NOT NULL DEFAULT FALSE,
    last_seen_at             TIMESTAMPTZ,
    theme_preference         VARCHAR(16)  NOT NULL DEFAULT 'dark',
    created_at               TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at               TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_users_email ON users(email);
CREATE INDEX idx_users_username ON users(username);

CREATE TABLE user_roles (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE CASCADE,
    PRIMARY KEY (user_id, role_id)
);

-- Sessions & Rotating Refresh Tokens (with Reuse Detection)
CREATE TABLE sessions (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id      UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_agent   VARCHAR(500),
    ip_address   VARCHAR(64),
    revoked      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at   TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_sessions_user ON sessions(user_id);

CREATE TABLE refresh_tokens (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id       UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    session_id    UUID         NOT NULL REFERENCES sessions(id) ON DELETE CASCADE,
    token_hash    VARCHAR(128) NOT NULL UNIQUE,
    family_id     UUID         NOT NULL,
    revoked       BOOLEAN      NOT NULL DEFAULT FALSE,
    replaced_by   UUID,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at    TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens(family_id);
CREATE INDEX idx_refresh_tokens_user ON refresh_tokens(user_id);

-- User Blocks & Moderation Reports
CREATE TABLE user_blocks (
    blocker_id UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (blocker_id, blocked_id)
);

CREATE TABLE reports (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id      UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reported_user_id UUID         REFERENCES users(id) ON DELETE SET NULL,
    message_id       UUID,
    reason           VARCHAR(100) NOT NULL,
    details          VARCHAR(1000),
    status           VARCHAR(30)  NOT NULL DEFAULT 'OPEN',
    reviewed_by      UUID         REFERENCES users(id) ON DELETE SET NULL,
    reviewed_at      TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_reports_status ON reports(status);

-- Conversations & Membership
CREATE TABLE conversations (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    type            VARCHAR(20)  NOT NULL, -- DIRECT, GROUP, AI
    title           VARCHAR(150),
    description     VARCHAR(500),
    avatar_url      VARCHAR(500),
    direct_key      VARCHAR(120) UNIQUE,   -- sorted userA:userB for DIRECT dedup
    created_by      UUID         NOT NULL REFERENCES users(id),
    last_message_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_conversations_last_msg ON conversations(last_message_at DESC);

CREATE TABLE conversation_members (
    conversation_id      UUID        NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    user_id              UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role                 VARCHAR(20) NOT NULL DEFAULT 'MEMBER', -- OWNER, ADMIN, MEMBER
    archived             BOOLEAN     NOT NULL DEFAULT FALSE,
    muted                BOOLEAN     NOT NULL DEFAULT FALSE,
    last_read_message_id UUID,
    last_read_at         TIMESTAMPTZ,
    joined_at            TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (conversation_id, user_id)
);
CREATE INDEX idx_conv_members_user ON conversation_members(user_id);

-- Messages
CREATE TABLE messages (
    id                 UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id    UUID        NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    sender_id          UUID        REFERENCES users(id) ON DELETE SET NULL,
    reply_to_id        UUID        REFERENCES messages(id) ON DELETE SET NULL,
    content            TEXT        NOT NULL,
    type               VARCHAR(20) NOT NULL DEFAULT 'TEXT', -- TEXT, IMAGE, FILE, SYSTEM, AI
    ai_generated       BOOLEAN     NOT NULL DEFAULT FALSE,
    edited             BOOLEAN     NOT NULL DEFAULT FALSE,
    deleted            BOOLEAN     NOT NULL DEFAULT FALSE,
    delivered_at       TIMESTAMPTZ,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_messages_conv_created ON messages(conversation_id, created_at DESC);

-- Message Reactions
CREATE TABLE message_reactions (
    message_id UUID        NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    emoji      VARCHAR(16) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (message_id, user_id, emoji)
);

-- Read Receipts
CREATE TABLE read_receipts (
    message_id UUID        NOT NULL REFERENCES messages(id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    read_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (message_id, user_id)
);

-- Attachments (private storage)
CREATE TABLE attachments (
    id               UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id  UUID         NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    message_id       UUID         REFERENCES messages(id) ON DELETE SET NULL,
    uploader_id      UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    original_name    VARCHAR(255) NOT NULL,
    stored_name      VARCHAR(255) NOT NULL UNIQUE,
    content_type     VARCHAR(120) NOT NULL,
    size_bytes       BIGINT       NOT NULL,
    sha256_hash      VARCHAR(64)  NOT NULL,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_attachments_conv ON attachments(conversation_id);

-- Notifications
CREATE TABLE notifications (
    id         UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id    UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type       VARCHAR(40)  NOT NULL,
    title      VARCHAR(160) NOT NULL,
    body       VARCHAR(500) NOT NULL,
    link       VARCHAR(255),
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_notifications_user_unread ON notifications(user_id, is_read, created_at DESC);

-- AI Usage Records
CREATE TABLE ai_usage_records (
    id             UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id        UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    feature        VARCHAR(40) NOT NULL, -- CHAT, SUMMARIZE, TRANSLATE, GRAMMAR, REWRITE, REPLY_SUGGEST, DOC_QA
    model          VARCHAR(100),
    input_tokens   INT         NOT NULL DEFAULT 0,
    output_tokens  INT         NOT NULL DEFAULT 0,
    latency_ms     BIGINT      NOT NULL DEFAULT 0,
    success        BOOLEAN     NOT NULL DEFAULT TRUE,
    error_code     VARCHAR(60),
    created_at     TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_ai_usage_user_date ON ai_usage_records(user_id, created_at DESC);

-- Call History (WebRTC signaling metadata)
CREATE TABLE call_history (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID        NOT NULL REFERENCES conversations(id) ON DELETE CASCADE,
    caller_id       UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    callee_id       UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    call_type       VARCHAR(16) NOT NULL, -- VOICE, VIDEO
    status          VARCHAR(24) NOT NULL, -- RINGING, ACCEPTED, REJECTED, MISSED, ENDED
    started_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    answered_at     TIMESTAMPTZ,
    ended_at        TIMESTAMPTZ,
    duration_sec    INT         NOT NULL DEFAULT 0
);
CREATE INDEX idx_calls_user ON call_history(caller_id, started_at DESC);
CREATE INDEX idx_calls_callee ON call_history(callee_id, started_at DESC);

-- Audit Logs
CREATE TABLE audit_logs (
    id            UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id      UUID         REFERENCES users(id) ON DELETE SET NULL,
    action        VARCHAR(80)  NOT NULL,
    resource_type VARCHAR(50),
    resource_id   VARCHAR(100),
    ip_address    VARCHAR(64),
    metadata      VARCHAR(1000),
    success       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_audit_logs_created ON audit_logs(created_at DESC);
CREATE INDEX idx_audit_logs_actor ON audit_logs(actor_id, created_at DESC);

-- Seed default roles & permissions
INSERT INTO roles (name, description) VALUES
    ('ROLE_USER', 'Standard NexChat AI user'),
    ('ROLE_ADMIN', 'Platform administrator with moderation and audit access');

INSERT INTO permissions (code, description) VALUES
    ('CHAT_READ', 'Read own conversations and messages'),
    ('CHAT_WRITE', 'Send messages and upload attachments'),
    ('AI_USE', 'Use NexChat AI assistant features'),
    ('ADMIN_USERS', 'Manage user accounts'),
    ('ADMIN_REPORTS', 'Review moderation reports'),
    ('ADMIN_AUDIT', 'View security audit logs');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'ROLE_USER' AND p.code IN ('CHAT_READ', 'CHAT_WRITE', 'AI_USE');

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r, permissions p
WHERE r.name = 'ROLE_ADMIN';
