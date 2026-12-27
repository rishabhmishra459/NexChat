package com.nexchat.ai;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "ai_usage_records")
public class AiUsageRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(nullable = false, length = 40)
    private String feature;

    @Column(length = 100)
    private String model;

    @Column(name = "input_tokens", nullable = false)
    private int inputTokens = 0;

    @Column(name = "output_tokens", nullable = false)
    private int outputTokens = 0;

    @Column(name = "latency_ms", nullable = false)
    private long latencyMs = 0;

    @Column(nullable = false)
    private boolean success = true;

    @Column(name = "error_code", length = 60)
    private String errorCode;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public AiUsageRecord() {}

    public AiUsageRecord(UUID userId, String feature, String model, long latencyMs, boolean success, String errorCode) {
        this.userId = userId;
        this.feature = feature;
        this.model = model;
        this.latencyMs = latencyMs;
        this.success = success;
        this.errorCode = errorCode;
    }

    public UUID getId() { return id; }
    public UUID getUserId() { return userId; }
    public String getFeature() { return feature; }
    public String getModel() { return model; }
    public long getLatencyMs() { return latencyMs; }
    public boolean isSuccess() { return success; }
    public Instant getCreatedAt() { return createdAt; }
}
