package com.zjgsu.lby.part.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "part_reservations")
public class PartReservation {
    @Id
    @Column(name = "work_order_id", length = 36, nullable = false, updatable = false)
    private String workOrderId;
    @Column(name = "part_id", length = 36, nullable = false, updatable = false)
    private String partId;
    @Column(nullable = false, updatable = false)
    private int quantity;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;
    @Column(name = "released_at")
    private Instant releasedAt;

    protected PartReservation() {
    }

    public PartReservation(String workOrderId, String partId, int quantity) {
        this.workOrderId = workOrderId;
        this.partId = partId;
        this.quantity = quantity;
        this.status = Status.ACTIVE;
        this.createdAt = Instant.now();
    }

    public void release() {
        if (status == Status.ACTIVE) {
            status = Status.RELEASED;
            releasedAt = Instant.now();
        }
    }

    public String getWorkOrderId() { return workOrderId; }
    public String getPartId() { return partId; }
    public int getQuantity() { return quantity; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getReleasedAt() { return releasedAt; }

    public enum Status {
        ACTIVE,
        RELEASED
    }
}
