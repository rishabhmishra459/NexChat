package com.nexchat.calls;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface CallHistoryRepository extends JpaRepository<CallHistory, UUID> {
    List<CallHistory> findByCallerIdOrCalleeIdOrderByStartedAtDesc(UUID callerId, UUID calleeId);
}
