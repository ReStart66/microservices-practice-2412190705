package com.zjgsu.lby.workorder.event;

import com.zjgsu.lby.workorder.config.RabbitTopologyConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@ConditionalOnProperty(name = "app.events.enabled", havingValue = "true", matchIfMissing = true)
public class WorkOrderEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(WorkOrderEventPublisher.class);
    private final RabbitTemplate rabbitTemplate;

    public WorkOrderEventPublisher(RabbitTemplate rabbitTemplate) {
        this.rabbitTemplate = rabbitTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(WorkOrderCreatedEvent event) {
        try {
            rabbitTemplate.convertAndSend(RabbitTopologyConfig.EXCHANGE,
                RabbitTopologyConfig.ROUTING_KEY, event);
            log.info("WORK_ORDER_EVENT_SENT eventId={} workOrderId={} vehicleId={}",
                event.eventId(), event.workOrderId(), event.vehicleId());
        } catch (RuntimeException exception) {
            log.error("WORK_ORDER_EVENT_PUBLISH_FAILED eventId={} workOrderId={} vehicleId={}",
                event.eventId(), event.workOrderId(), event.vehicleId(), exception);
        }
    }
}
