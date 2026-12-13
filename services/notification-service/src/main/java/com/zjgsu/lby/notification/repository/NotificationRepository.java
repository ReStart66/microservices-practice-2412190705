package com.zjgsu.lby.notification.repository;

import com.zjgsu.lby.notification.model.MaintenanceNotification;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<MaintenanceNotification, String> {
    boolean existsByEventId(String eventId);
    List<MaintenanceNotification> findByWorkOrderIdOrderByCreatedAtDesc(String workOrderId);
}
