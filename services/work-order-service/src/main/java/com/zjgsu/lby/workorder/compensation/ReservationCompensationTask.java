package com.zjgsu.lby.workorder.compensation;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reservation_compensation_tasks", indexes = {
    @Index(name = "idx_compensation_status_next_attempt",
        columnList = "status,next_attempt_at")
})
public class ReservationCompensationTask {
    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "work_order_id", length = 36, nullable = false, updatable = false)
    private String workOrderId;

    @Column(name = "part_id", length = 36, nullable = false, updatable = false)
    private String partId;

    @Column(nullable = false, updatable = false)
    private int quantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CompensationTaskStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 2000)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected ReservationCompensationTask() {
    }

    public ReservationCompensationTask(String workOrderId, String partId, int quantity,
                                       Instant now, String error) {
        this.id = UUID.randomUUID().toString();
        this.workOrderId = workOrderId;
        this.partId = partId;
        this.quantity = quantity;
        this.status = CompensationTaskStatus.PENDING;
        this.attempts = 0;
        this.nextAttemptAt = now;
        this.lastError = error;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void markSucceeded(Instant now) {
        status = CompensationTaskStatus.SUCCEEDED;
        lastError = null;
        updatedAt = now;
    }

    public void markRetry(Instant now, Instant nextAttemptAt, String error, int maxAttempts) {
        attempts++;
        this.nextAttemptAt = nextAttemptAt;
        this.lastError = error;
        this.status = attempts >= maxAttempts
            ? CompensationTaskStatus.FAILED
            : CompensationTaskStatus.PENDING;
        updatedAt = now;
    }

    public String getId() { return id; }
    public String getWorkOrderId() { return workOrderId; }
    public String getPartId() { return partId; }
    public int getQuantity() { return quantity; }
    public CompensationTaskStatus getStatus() { return status; }
    public int getAttempts() { return attempts; }
    public Instant getNextAttemptAt() { return nextAttemptAt; }
    public String getLastError() { return lastError; }
}
