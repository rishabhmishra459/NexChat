package com.nexchat.messages;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MessageRepository extends JpaRepository<Message, UUID> {
    Page<Message> findByConversationIdOrderByCreatedAtDesc(UUID conversationId, Pageable pageable);
    Optional<Message> findFirstByConversationIdOrderByCreatedAtDesc(UUID conversationId);
    List<Message> findTop20ByConversationIdAndDeletedFalseOrderByCreatedAtDesc(UUID conversationId);

    long countByConversationIdAndSenderIdNotAndDeletedFalseAndCreatedAtAfter(
            UUID conversationId, UUID senderId, Instant after);

    @Query("SELECT m FROM Message m WHERE m.conversationId = :cid AND m.deleted = false AND LOWER(m.content) LIKE LOWER(CONCAT('%', :q, '%')) ORDER BY m.createdAt DESC")
    Page<Message> searchInConversation(@Param("cid") UUID conversationId, @Param("q") String query, Pageable pageable);
}
