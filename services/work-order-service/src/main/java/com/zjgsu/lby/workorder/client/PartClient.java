package com.zjgsu.lby.workorder.client;

import com.zjgsu.lby.workorder.dto.PartReservationRequest;
import com.zjgsu.lby.workorder.dto.ReleaseReservationRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "part-service")
public interface PartClient {

    @PostMapping("/api/parts/{id}/reservations")
    void reserve(@PathVariable("id") String id, @RequestBody PartReservationRequest request);

    @PostMapping("/api/parts/reservations/{workOrderId}/release")
    void release(@PathVariable("workOrderId") String workOrderId,
                 @RequestBody ReleaseReservationRequest request);
}
