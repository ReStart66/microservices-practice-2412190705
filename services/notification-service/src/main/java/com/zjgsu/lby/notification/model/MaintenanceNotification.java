package com.zjgsu.lby.notification.model;

import com.zjgsu.lby.event.WorkOrderCreatedEvent;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "maintenance_notifications",
    uniqueConstraints = @UniqueConstraint(name = "uk_notification_event_id", columnNames = "event_id"))
public class MaintenanceNotification {
    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;
    @Column(name = "event_id", length = 36, nullable = false, updatable = false)
    private String eventId;
    @Column(name = "work_order_id", length = 36, nullable = false)
    private String workOrderId;
    @Column(name = "vehicle_id", length = 36, nullable = false)
    private String vehicleId;
    @Column(name = "part_id", length = 36, nullable = false)
    private String partId;
    @Column(name = "part_quantity", nullable = false)
    private int partQuantity;
    @Column(name = "service_advisor_name", length = 100, nullable = false)
    private String serviceAdvisorName;
    @Column(nullable = false, length = 500)
    private String message;
    @Column(nullable = false, length = 20)
    private String status;
    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected MaintenanceNotification() {
    }

    public MaintenanceNotification(WorkOrderCreatedEvent event) {
        this.id = UUID.randomUUID().toString();
        this.eventId = event.eventId();
        this.workOrderId = event.workOrderId();
        this.vehicleId = event.vehicleId();
        this.partId = event.partId();
        this.partQuantity = event.partQuantity();
        this.serviceAdvisorName = event.serviceAdvisorName();
        this.message = "维修工单 " + event.workOrderId() + " 已创建，预留配件 "
            + event.partId() + " 数量 " + event.partQuantity();
        this.status = event.status();
        this.occurredAt = Instant.parse(event.occurredAt());
        this.createdAt = Instant.now();
    }

    public String getId() { return id; }
    public String getEventId() { return eventId; }
    public String getWorkOrderId() { return workOrderId; }
    public String getVehicleId() { return vehicleId; }
    public String getPartId() { return partId; }
    public int getPartQuantity() { return partQuantity; }
    public String getServiceAdvisorName() { return serviceAdvisorName; }
    public String getMessage() { return message; }
    public String getStatus() { return status; }
    public Instant getOccurredAt() { return occurredAt; }
    public Instant getCreatedAt() { return createdAt; }
}
