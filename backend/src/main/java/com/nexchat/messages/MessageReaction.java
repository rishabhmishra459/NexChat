package com.nexchat.messages;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "message_reactions")
public class MessageReaction {

    @EmbeddedId
    private ReactionId id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public MessageReaction() {}
    public MessageReaction(UUID messageId, UUID userId, String emoji) {
        this.id = new ReactionId(messageId, userId, emoji);
    }

    public ReactionId getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }

    @Embeddable
    public static class ReactionId implements Serializable {
        @Column(name = "message_id")
        private UUID messageId;
        @Column(name = "user_id")
        private UUID userId;
        @Column(length = 16)
        private String emoji;

        public ReactionId() {}
        public ReactionId(UUID messageId, UUID userId, String emoji) {
            this.messageId = messageId;
            this.userId = userId;
            this.emoji = emoji;
        }
        public UUID getMessageId() { return messageId; }
        public UUID getUserId() { return userId; }
        public String getEmoji() { return emoji; }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ReactionId that)) return false;
            return Objects.equals(messageId, that.messageId)
                    && Objects.equals(userId, that.userId)
                    && Objects.equals(emoji, that.emoji);
        }
        @Override public int hashCode() { return Objects.hash(messageId, userId, emoji); }
    }
}
