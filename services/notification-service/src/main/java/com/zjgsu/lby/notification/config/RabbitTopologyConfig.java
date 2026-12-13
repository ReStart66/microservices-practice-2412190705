package com.zjgsu.lby.notification.config;

import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConditionalOnProperty(name = "app.events.enabled", havingValue = "true", matchIfMissing = true)
public class RabbitTopologyConfig {
    public static final String EXCHANGE = "maintenance.work-order.exchange";
    public static final String ROUTING_KEY = "work-order.created";
    public static final String QUEUE = "maintenance.work-order.notification.queue";
    public static final String DLX = "maintenance.dlx.exchange";
    public static final String DLQ = "maintenance.work-order.notification.dlq";
    public static final String DEAD_ROUTING_KEY = "work-order.notification.dead";

    @Bean DirectExchange workOrderExchange() { return new DirectExchange(EXCHANGE); }

    @Bean DirectExchange deadLetterExchange() { return new DirectExchange(DLX); }

    @Bean Queue workOrderNotificationQueue() {
        return QueueBuilder.durable(QUEUE)
            .deadLetterExchange(DLX)
            .deadLetterRoutingKey(DEAD_ROUTING_KEY)
            .build();
    }

    @Bean Queue deadLetterQueue() { return QueueBuilder.durable(DLQ).build(); }

    @Bean Binding workOrderBinding(Queue workOrderNotificationQueue, DirectExchange workOrderExchange) {
        return BindingBuilder.bind(workOrderNotificationQueue).to(workOrderExchange).with(ROUTING_KEY);
    }

    @Bean Binding deadLetterBinding(Queue deadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(DEAD_ROUTING_KEY);
    }

    @Bean MessageConverter messageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}
