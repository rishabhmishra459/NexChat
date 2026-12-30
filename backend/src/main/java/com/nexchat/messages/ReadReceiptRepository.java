package com.nexchat.messages;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface ReadReceiptRepository extends JpaRepository<ReadReceipt, ReadReceipt.ReceiptId> {
    List<ReadReceipt> findByIdMessageId(UUID messageId);
    List<ReadReceipt> findByIdMessageIdIn(Collection<UUID> messageIds);
}
