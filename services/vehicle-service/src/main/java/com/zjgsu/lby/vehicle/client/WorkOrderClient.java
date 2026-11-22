package com.zjgsu.lby.vehicle.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@FeignClient(name = "work-order-service")
public interface WorkOrderClient {

    @GetMapping("/api/work-orders/internal/active-exists")
    boolean hasActiveOrders(@RequestParam("vehicleId") String vehicleId);
}
