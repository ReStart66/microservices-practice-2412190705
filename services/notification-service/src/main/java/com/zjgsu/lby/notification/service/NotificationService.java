package com.zjgsu.lby.notification.service;

import com.zjgsu.lby.event.WorkOrderCreatedEvent;
import com.zjgsu.lby.notification.model.MaintenanceNotification;
import com.zjgsu.lby.notification.repository.NotificationRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final NotificationRepository notifications;

    public NotificationService(NotificationRepository notifications) {
        this.notifications = notifications;
    }

    @Transactional
    public boolean createIfAbsent(WorkOrderCreatedEvent event) {
        if (notifications.existsByEventId(event.eventId())) {
            return false;
        }
        notifications.save(new MaintenanceNotification(event));
        return true;
    }

    @Transactional(readOnly = true)
    public List<MaintenanceNotification> findByWorkOrderId(String workOrderId) {
        return notifications.findByWorkOrderIdOrderByCreatedAtDesc(workOrderId);
    }
}
