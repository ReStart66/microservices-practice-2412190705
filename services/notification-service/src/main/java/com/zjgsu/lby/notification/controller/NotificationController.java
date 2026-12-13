package com.zjgsu.lby.notification.controller;

import com.zjgsu.lby.notification.model.MaintenanceNotification;
import com.zjgsu.lby.notification.service.NotificationService;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
public class NotificationController {
    private final NotificationService notifications;

    public NotificationController(NotificationService notifications) {
        this.notifications = notifications;
    }

    @GetMapping("/work-order/{workOrderId}")
    public List<NotificationResponse> findByWorkOrder(@PathVariable String workOrderId) {
        return notifications.findByWorkOrderId(workOrderId).stream()
            .map(NotificationResponse::from)
            .toList();
    }

    public record NotificationResponse(
        String id,
        String eventId,
        String workOrderId,
        String vehicleId,
        String partId,
        int partQuantity,
        String serviceAdvisorName,
        String message,
        String status,
        Instant occurredAt,
        Instant createdAt) {
        static NotificationResponse from(MaintenanceNotification notification) {
            return new NotificationResponse(
                notification.getId(),
                notification.getEventId(),
                notification.getWorkOrderId(),
                notification.getVehicleId(),
                notification.getPartId(),
                notification.getPartQuantity(),
                notification.getServiceAdvisorName(),
                notification.getMessage(),
                notification.getStatus(),
                notification.getOccurredAt(),
                notification.getCreatedAt());
        }
    }
}
