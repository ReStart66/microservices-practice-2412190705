package com.zjgsu.lby.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zjgsu.lby.event.WorkOrderCreatedEvent;
import com.zjgsu.lby.notification.listener.NotificationListener;
import com.zjgsu.lby.notification.repository.NotificationRepository;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class NotificationListenerTest {
    @Autowired
    private NotificationListener listener;
    @Autowired
    private NotificationRepository repository;

    @BeforeEach
    void clear() {
        repository.deleteAll();
    }

    @Test
    void duplicateEventCreatesOnlyOneNotification() {
        WorkOrderCreatedEvent event = new WorkOrderCreatedEvent(
            "event-1", "WorkOrderCreated", "work-order-1", "vehicle-1", "part-1",
            2, "Advisor", "Technician", "CREATED", Instant.now().toString());

        assertTrue(listener.handleForTest(event));
        assertFalse(listener.handleForTest(event));
        assertEquals(1, repository.count());
    }
}
