package com.nexchat.moderation;

import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reports")
public class Report {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "reporter_id", nullable = false)
    private UUID reporterId;

    @Column(name = "reported_user_id")
    private UUID reportedUserId;

    @Column(name = "message_id")
    private UUID messageId;

    @Column(nullable = false, length = 100)
    private String reason;

    @Column(length = 1000)
    private String details;

    @Column(nullable = false, length = 30)
    private String status = "OPEN";

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();

    public Report() {}

    public Report(UUID reporterId, UUID reportedUserId, UUID messageId, String reason, String details) {
        this.reporterId = reporterId;
        this.reportedUserId = reportedUserId;
        this.messageId = messageId;
        this.reason = reason;
        this.details = details;
    }

    public UUID getId() { return id; }
    public UUID getReporterId() { return reporterId; }
    public UUID getReportedUserId() { return reportedUserId; }
    public UUID getMessageId() { return messageId; }
    public String getReason() { return reason; }
    public String getDetails() { return details; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public UUID getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(UUID reviewedBy) { this.reviewedBy = reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public void setReviewedAt(Instant reviewedAt) { this.reviewedAt = reviewedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
