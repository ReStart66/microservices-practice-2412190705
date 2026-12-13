package com.zjgsu.lby.notification.listener;

import com.zjgsu.lby.event.WorkOrderCreatedEvent;
import com.zjgsu.lby.notification.config.RabbitTopologyConfig;
import com.zjgsu.lby.notification.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class NotificationListener {
    private static final Logger log = LoggerFactory.getLogger(NotificationListener.class);
    private final NotificationService notifications;

    public NotificationListener(NotificationService notifications) {
        this.notifications = notifications;
    }

    @RabbitListener(queues = RabbitTopologyConfig.QUEUE)
    public void onWorkOrderCreated(WorkOrderCreatedEvent event) {
        try {
            boolean created = notifications.createIfAbsent(event);
            log.info("WORK_ORDER_EVENT_CONSUMED eventId={} workOrderId={} duplicate={}",
                event.eventId(), event.workOrderId(), !created);
        } catch (RuntimeException exception) {
            log.error("WORK_ORDER_EVENT_CONSUME_FAILED eventId={} workOrderId={}",
                event.eventId(), event.workOrderId(), exception);
            throw exception;
        }
    }

    public boolean handleForTest(WorkOrderCreatedEvent event) {
        return notifications.createIfAbsent(event);
    }
}
