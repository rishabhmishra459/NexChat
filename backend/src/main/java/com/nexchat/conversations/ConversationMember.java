package com.nexchat.conversations;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "conversation_members")
public class ConversationMember {

    @EmbeddedId
    private MemberId id;

    @Column(nullable = false, length = 20)
    private String role = "MEMBER"; // OWNER, ADMIN, MEMBER

    @Column(nullable = false)
    private boolean archived = false;

    @Column(nullable = false)
    private boolean muted = false;

    @Column(name = "last_read_message_id")
    private UUID lastReadMessageId;

    @Column(name = "last_read_at")
    private Instant lastReadAt;

    @Column(name = "joined_at", nullable = false)
    private Instant joinedAt = Instant.now();

    public ConversationMember() {}
    public ConversationMember(UUID conversationId, UUID userId, String role) {
        this.id = new MemberId(conversationId, userId);
        this.role = role;
    }

    public MemberId getId() { return id; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public boolean isArchived() { return archived; }
    public void setArchived(boolean archived) { this.archived = archived; }
    public boolean isMuted() { return muted; }
    public void setMuted(boolean muted) { this.muted = muted; }
    public UUID getLastReadMessageId() { return lastReadMessageId; }
    public void setLastReadMessageId(UUID lastReadMessageId) { this.lastReadMessageId = lastReadMessageId; }
    public Instant getLastReadAt() { return lastReadAt; }
    public void setLastReadAt(Instant lastReadAt) { this.lastReadAt = lastReadAt; }
    public Instant getJoinedAt() { return joinedAt; }

    @Embeddable
    public static class MemberId implements Serializable {
        @Column(name = "conversation_id")
        private UUID conversationId;
        @Column(name = "user_id")
        private UUID userId;

        public MemberId() {}
        public MemberId(UUID conversationId, UUID userId) {
            this.conversationId = conversationId;
            this.userId = userId;
        }
        public UUID getConversationId() { return conversationId; }
        public UUID getUserId() { return userId; }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof MemberId that)) return false;
            return Objects.equals(conversationId, that.conversationId) && Objects.equals(userId, that.userId);
        }
        @Override public int hashCode() { return Objects.hash(conversationId, userId); }
    }
}
