package com.zjgsu.lby.vehicle.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.BDDMockito.given;

import com.zjgsu.lby.vehicle.client.WorkOrderClient;
import com.zjgsu.lby.vehicle.dto.VehicleCreateRequest;
import com.zjgsu.lby.vehicle.exception.BusinessRuleException;
import com.zjgsu.lby.vehicle.exception.ResourceNotFoundException;
import com.zjgsu.lby.vehicle.model.Vehicle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class VehicleServiceTest {
    @Autowired VehicleService vehicles;
    @MockitoBean WorkOrderClient workOrderClient;

    @Test
    void createsAndRejectsDuplicatePlate() {
        vehicles.create(new VehicleCreateRequest("Tester", "v-001", "Brand", "Model", 100));
        assertEquals(1, vehicles.findAll().size());
        assertThrows(BusinessRuleException.class,
            () -> vehicles.create(new VehicleCreateRequest("Other", "V-001", "Brand", "Model", 200)));
    }

    @Test
    void refusesArchiveWithActiveOrderAndSoftDeletesOtherwise() {
        Vehicle vehicle = vehicles.create(
            new VehicleCreateRequest("Tester", "v-002", "Brand", "Model", 100));
        given(workOrderClient.hasActiveOrders(vehicle.getId())).willReturn(true);
        assertThrows(BusinessRuleException.class, () -> vehicles.archive(vehicle.getId()));

        given(workOrderClient.hasActiveOrders(vehicle.getId())).willReturn(false);
        vehicles.archive(vehicle.getId());

        assertEquals(0, vehicles.findAll().size());
        assertThrows(ResourceNotFoundException.class, () -> vehicles.findById(vehicle.getId()));
    }
}
