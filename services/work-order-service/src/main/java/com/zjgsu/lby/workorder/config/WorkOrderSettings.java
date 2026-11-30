package com.zjgsu.lby.workorder.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.context.config.annotation.RefreshScope;
import org.springframework.stereotype.Component;

@RefreshScope
@Component
public class WorkOrderSettings {
    @Value("${maintenance.environment:dev}")
    private String environment;

    @Value("${maintenance.work-order.compensation-enabled:true}")
    private boolean compensationEnabled;

    public String environment() {
        return environment;
    }

    public boolean compensationEnabled() {
        return compensationEnabled;
    }
}
