package com.zjgsu.lby.workorder.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.zjgsu.lby.workorder.client.PartClient;
import com.zjgsu.lby.workorder.client.VehicleClient;
import com.zjgsu.lby.workorder.client.VehicleSummary;
import com.zjgsu.lby.workorder.dto.WorkOrderCreateRequest;
import com.zjgsu.lby.workorder.exception.BusinessRuleException;
import com.zjgsu.lby.workorder.model.WorkOrder;
import com.zjgsu.lby.workorder.model.WorkOrderStatus;
import com.zjgsu.lby.workorder.repository.WorkOrderRepository;
import feign.FeignException;
import java.util.Set;
import org.junit.jupiter.api.Test;

class WorkOrderServiceTest {
    private final WorkOrderRepository repository = mock(WorkOrderRepository.class);
    private final VehicleClient vehicleClient = mock(VehicleClient.class);
    private final PartClient partClient = mock(PartClient.class);
    private final WorkOrderService service =
        new WorkOrderService(repository, vehicleClient, partClient);

    private final WorkOrderCreateRequest request = new WorkOrderCreateRequest(
        "v1", "p1", 2, "Advisor", "Technician", "Engine noise");

    @Test
    void createsOrderAfterVehicleAndPartChecks() {
        given(vehicleClient.findById("v1")).willReturn(new VehicleSummary("v1", "A12345", "Owner"));
        given(repository.save(any(WorkOrder.class))).willAnswer(call -> call.getArgument(0));

        WorkOrder order = service.create(request);

        assertEquals("v1", order.getVehicleId());
        assertEquals("p1", order.getPartId());
        assertEquals(WorkOrderStatus.CREATED, order.getStatus());
        verify(vehicleClient).findById("v1");
        verify(partClient).reserve(org.mockito.ArgumentMatchers.eq("p1"), any());
    }

    @Test
    void rejectsDuplicateActiveOrderBeforeFeignCalls() {
        given(repository.existsByVehicleIdAndStatusIn("v1",
            Set.of(WorkOrderStatus.CREATED, WorkOrderStatus.IN_PROGRESS))).willReturn(true);

        assertThrows(BusinessRuleException.class, () -> service.create(request));
        verifyNoInteractions(vehicleClient, partClient);
    }

    @Test
    void missingVehicleDoesNotReservePart() {
        doThrow(mock(FeignException.NotFound.class)).when(vehicleClient).findById("v1");

        assertThrows(FeignException.NotFound.class, () -> service.create(request));
        verify(partClient, never()).reserve(any(), any());
    }

    @Test
    void unavailableVehicleDoesNotReservePart() {
        doThrow(mock(FeignException.class)).when(vehicleClient).findById("v1");

        assertThrows(FeignException.class, () -> service.create(request));
        verify(partClient, never()).reserve(any(), any());
        verify(repository, never()).save(any());
    }
}