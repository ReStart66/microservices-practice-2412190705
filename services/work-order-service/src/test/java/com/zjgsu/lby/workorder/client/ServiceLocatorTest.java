package com.zjgsu.lby.workorder.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.zjgsu.lby.workorder.exception.DependencyUnavailableException;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.client.DefaultServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;

class ServiceLocatorTest {
    private final DiscoveryClient discoveryClient = mock(DiscoveryClient.class);
    private final ServiceLocator serviceLocator = new ServiceLocator(discoveryClient);

    @Test
    void returnsCurrentInstanceUri() {
        given(discoveryClient.getInstances("vehicle-service")).willReturn(List.of(
            new DefaultServiceInstance("v1", "vehicle-service", "172.20.0.5", 8081, false)));

        assertEquals("http://172.20.0.5:8081", serviceLocator.baseUrl("vehicle-service"));
    }

    @Test
    void rejectsEmptyInstanceList() {
        given(discoveryClient.getInstances("part-service")).willReturn(List.of());

        assertThrows(DependencyUnavailableException.class,
            () -> serviceLocator.baseUrl("part-service"));
    }
}