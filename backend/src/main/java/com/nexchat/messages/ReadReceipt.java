package com.nexchat.messages;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "read_receipts")
public class ReadReceipt {
    @EmbeddedId
    private ReceiptId id;

    @Column(name = "read_at", nullable = false)
    private Instant readAt = Instant.now();

    public ReadReceipt() {}
    public ReadReceipt(UUID messageId, UUID userId) {
        this.id = new ReceiptId(messageId, userId);
    }

    public ReceiptId getId() { return id; }
    public Instant getReadAt() { return readAt; }

    @Embeddable
    public static class ReceiptId implements Serializable {
        @Column(name = "message_id")
        private UUID messageId;
        @Column(name = "user_id")
        private UUID userId;

        public ReceiptId() {}
        public ReceiptId(UUID messageId, UUID userId) {
            this.messageId = messageId;
            this.userId = userId;
        }
        public UUID getMessageId() { return messageId; }
        public UUID getUserId() { return userId; }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ReceiptId that)) return false;
            return Objects.equals(messageId, that.messageId) && Objects.equals(userId, that.userId);
        }
        @Override public int hashCode() { return Objects.hash(messageId, userId); }
    }
}
