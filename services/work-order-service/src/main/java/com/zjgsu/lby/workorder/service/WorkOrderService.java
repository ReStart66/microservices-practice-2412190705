package com.zjgsu.lby.workorder.service;

import com.zjgsu.lby.workorder.client.PartClient;
import com.zjgsu.lby.workorder.compensation.ReservationCompensationService;
import com.zjgsu.lby.workorder.config.WorkOrderSettings;
import com.zjgsu.lby.workorder.client.VehicleClient;
import com.zjgsu.lby.workorder.client.VehicleSummary;
import com.zjgsu.lby.workorder.dto.WorkOrderCreateRequest;
import com.zjgsu.lby.workorder.dto.PartReservationRequest;
import com.zjgsu.lby.workorder.dto.ReleaseReservationRequest;
import com.zjgsu.lby.workorder.event.WorkOrderCreatedEvent;
import com.zjgsu.lby.workorder.exception.BusinessRuleException;
import com.zjgsu.lby.workorder.exception.DependencyUnavailableException;
import com.zjgsu.lby.workorder.exception.ResourceNotFoundException;
import com.zjgsu.lby.workorder.model.WorkOrder;
import com.zjgsu.lby.workorder.model.WorkOrderStatus;
import com.zjgsu.lby.workorder.repository.WorkOrderRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

@Service
public class WorkOrderService {
    private static final Set<WorkOrderStatus> ACTIVE_STATUSES =
        Set.of(WorkOrderStatus.CREATED, WorkOrderStatus.IN_PROGRESS);

    private final WorkOrderRepository workOrders;
    private final VehicleClient vehicleClient;
    private final PartClient partClient;
    private final WorkOrderSettings settings;
    private final ApplicationEventPublisher eventPublisher;
    private final ReservationCompensationService compensationService;

    public WorkOrderService(WorkOrderRepository workOrders, VehicleClient vehicleClient,
                            PartClient partClient, WorkOrderSettings settings,
                            ApplicationEventPublisher eventPublisher,
                            ReservationCompensationService compensationService) {
        this.workOrders = workOrders;
        this.vehicleClient = vehicleClient;
        this.partClient = partClient;
        this.settings = settings;
        this.eventPublisher = eventPublisher;
        this.compensationService = compensationService;
    }

    @Transactional
    public WorkOrder create(WorkOrderCreateRequest request) {
        if (workOrders.existsByVehicleIdAndStatusIn(request.vehicleId(), ACTIVE_STATUSES)) {
            throw new BusinessRuleException("该车辆已有未完成工单，不能重复创建");
        }
        VehicleSummary vehicle = vehicleClient.findById(request.vehicleId());
        if (vehicle == null) {
            throw new DependencyUnavailableException("车辆服务返回空响应");
        }
        String workOrderId = UUID.randomUUID().toString();
        partClient.reserve(request.partId(),
            new PartReservationRequest(workOrderId, request.partQuantity()));
        try {
            WorkOrder saved = workOrders.save(new WorkOrder(workOrderId, request.vehicleId(),
                request.partId(), request.partQuantity(), request.serviceAdvisorName().trim(),
                request.technicianName().trim(), request.faultDescription().trim()));
            eventPublisher.publishEvent(new WorkOrderCreatedEvent(
                UUID.randomUUID().toString(), "WorkOrderCreated", saved.getId(), saved.getVehicleId(),
                saved.getPartId(), saved.getPartQuantity(), saved.getServiceAdvisorName(),
                saved.getTechnicianName(), saved.getStatus().name(), saved.getCreatedAt().toString()));
            return saved;
        } catch (RuntimeException exception) {
            if (settings.compensationEnabled()) {
                try {
                    partClient.release(workOrderId,
                        new ReleaseReservationRequest(request.partId(), request.partQuantity()));
                } catch (RuntimeException compensationFailure) {
                    try {
                        compensationService.recordFailure(workOrderId, request.partId(),
                            request.partQuantity(), compensationFailure);
                    } catch (RuntimeException recordFailure) {
                        exception.addSuppressed(recordFailure);
                    }
                    exception.addSuppressed(compensationFailure);
                }
            }
            throw exception;
        }
    }

    @Transactional(readOnly = true)
    public List<WorkOrder> findAll(String vehicleId) {
        if (StringUtils.hasText(vehicleId)) {
            return workOrders.findByVehicleIdOrderByCreatedAtDesc(vehicleId);
        }
        return workOrders.findAllByOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public WorkOrder findById(String id) {
        return workOrders.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException("维修工单不存在: " + id));
    }

    @Transactional(readOnly = true)
    public boolean hasActiveOrders(String vehicleId) {
        return workOrders.existsByVehicleIdAndStatusIn(vehicleId, ACTIVE_STATUSES);
    }

    @Transactional
    public WorkOrder complete(String id) {
        WorkOrder workOrder = findById(id);
        if (workOrder.getStatus() != WorkOrderStatus.CREATED) {
            throw new BusinessRuleException("只有 CREATED 状态的工单可以完成: " + id);
        }
        workOrder.complete();
        return workOrders.save(workOrder);
    }

    @Transactional
    public WorkOrder cancel(String id) {
        WorkOrder workOrder = findById(id);
        if (workOrder.getStatus() == WorkOrderStatus.CANCELLED) {
            return workOrder;
        }
        if (workOrder.getStatus() != WorkOrderStatus.CREATED) {
            throw new BusinessRuleException("只有 CREATED 状态的工单可以取消: " + id);
        }
        partClient.release(id, new ReleaseReservationRequest(workOrder.getPartId(), workOrder.getPartQuantity()));
        workOrder.cancel();
        return workOrders.save(workOrder);
    }
}
