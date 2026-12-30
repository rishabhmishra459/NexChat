package com.nexchat.messages;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface MessageReactionRepository extends JpaRepository<MessageReaction, MessageReaction.ReactionId> {
    List<MessageReaction> findByIdMessageId(UUID messageId);
    List<MessageReaction> findByIdMessageIdIn(Collection<UUID> messageIds);
}
