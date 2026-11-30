package com.zjgsu.lby.part.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

@RefreshScope
@Component
public class PartSettings {
    @Value("${maintenance.environment:dev}")
    private String environment;

    @Value("${maintenance.part.low-stock-threshold:5}")
    private int lowStockThreshold;

    public String environment() {
        return environment;
    }

    public int lowStockThreshold() {
        return lowStockThreshold;
    }
}
