package com.nexchat.users;

import jakarta.persistence.*;
import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Entity
@Table(name = "user_blocks")
public class UserBlock {

    @EmbeddedId
    private UserBlockId id;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public UserBlock() {}
    public UserBlock(UUID blockerId, UUID blockedId) {
        this.id = new UserBlockId(blockerId, blockedId);
    }

    public UserBlockId getId() { return id; }
    public Instant getCreatedAt() { return createdAt; }

    @Embeddable
    public static class UserBlockId implements Serializable {
        @Column(name = "blocker_id")
        private UUID blockerId;
        @Column(name = "blocked_id")
        private UUID blockedId;

        public UserBlockId() {}
        public UserBlockId(UUID blockerId, UUID blockedId) {
            this.blockerId = blockerId;
            this.blockedId = blockedId;
        }
        public UUID getBlockerId() { return blockerId; }
        public UUID getBlockedId() { return blockedId; }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof UserBlockId that)) return false;
            return Objects.equals(blockerId, that.blockerId) && Objects.equals(blockedId, that.blockedId);
        }
        @Override public int hashCode() { return Objects.hash(blockerId, blockedId); }
    }
}
