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

    @Value("${maintenance.work-order.compensation-retry-enabled:true}")
    private boolean compensationRetryEnabled;

    @Value("${maintenance.work-order.compensation-max-attempts:5}")
    private int compensationMaxAttempts;

    public String environment() { return environment; }
    public boolean compensationEnabled() { return compensationEnabled; }
    public boolean compensationRetryEnabled() { return compensationRetryEnabled; }
    public int compensationMaxAttempts() { return compensationMaxAttempts; }
}
