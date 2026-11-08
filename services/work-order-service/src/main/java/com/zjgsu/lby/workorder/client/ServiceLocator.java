package com.zjgsu.lby.workorder.client;

import com.zjgsu.lby.workorder.exception.DependencyUnavailableException;
import java.util.List;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Component;

@Component
public class ServiceLocator {
    private final DiscoveryClient discoveryClient;

    public ServiceLocator(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    public String baseUrl(String serviceName) {
        List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
        if (instances.isEmpty()) {
            throw new DependencyUnavailableException("服务暂无可用实例: " + serviceName);
        }
        return instances.getFirst().getUri().toString();
    }
}