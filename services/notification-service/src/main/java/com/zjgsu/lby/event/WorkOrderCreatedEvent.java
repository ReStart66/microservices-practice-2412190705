package com.zjgsu.lby.event;

public record WorkOrderCreatedEvent(
    String eventId,
    String type,
    String workOrderId,
    String vehicleId,
    String partId,
    int partQuantity,
    String serviceAdvisorName,
    String technicianName,
    String status,
    String occurredAt) {
}
