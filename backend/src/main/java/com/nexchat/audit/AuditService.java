package com.nexchat.audit;

import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Async
    public void log(UUID actorId, String action, String resourceType, String resourceId,
                    String ipAddress, String metadata, boolean success) {
        AuditLog entry = new AuditLog(actorId, action, resourceType, resourceId, ipAddress, metadata, success);
        repository.save(entry);
    }

    public void logSync(UUID actorId, String action, String resourceType, String resourceId,
                        String ipAddress, String metadata, boolean success) {
        repository.save(new AuditLog(actorId, action, resourceType, resourceId, ipAddress, metadata, success));
    }
}
