package com.nexchat.conversations;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ConversationMemberRepository extends JpaRepository<ConversationMember, ConversationMember.MemberId> {
    boolean existsByIdConversationIdAndIdUserId(UUID conversationId, UUID userId);
    Optional<ConversationMember> findByIdConversationIdAndIdUserId(UUID conversationId, UUID userId);
    List<ConversationMember> findByIdUserId(UUID userId);
    List<ConversationMember> findByIdConversationId(UUID conversationId);
    List<ConversationMember> findByIdConversationIdIn(Collection<UUID> conversationIds);
}
