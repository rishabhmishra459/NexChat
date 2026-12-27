package com.nexchat.ai;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.Instant;
import java.util.UUID;

public interface AiUsageRecordRepository extends JpaRepository<AiUsageRecord, UUID> {
    long countByUserIdAndCreatedAtAfter(UUID userId, Instant after);
}
