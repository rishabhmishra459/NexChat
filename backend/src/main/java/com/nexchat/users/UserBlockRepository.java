package com.nexchat.users;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface UserBlockRepository extends JpaRepository<UserBlock, UserBlock.UserBlockId> {
    boolean existsByIdBlockerIdAndIdBlockedId(UUID blockerId, UUID blockedId);
    List<UserBlock> findByIdBlockerId(UUID blockerId);
}
