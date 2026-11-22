package com.zjgsu.lby.vehicle.service;

import com.zjgsu.lby.vehicle.client.WorkOrderClient;
import com.zjgsu.lby.vehicle.dto.VehicleCreateRequest;
import com.zjgsu.lby.vehicle.exception.BusinessRuleException;
import com.zjgsu.lby.vehicle.exception.DependencyUnavailableException;
import com.zjgsu.lby.vehicle.exception.ResourceNotFoundException;
import com.zjgsu.lby.vehicle.model.Vehicle;
import com.zjgsu.lby.vehicle.repository.VehicleRepository;
import feign.FeignException;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VehicleService {
    private final VehicleRepository vehicles;
    private final WorkOrderClient workOrderClient;

    public VehicleService(VehicleRepository vehicles, WorkOrderClient workOrderClient) {
        this.vehicles = vehicles;
        this.workOrderClient = workOrderClient;
    }

    @Transactional
    public Vehicle create(VehicleCreateRequest request) {
        String plate = normalize(request.plateNumber());
        if (vehicles.existsByPlateNumber(plate)) {
            throw new BusinessRuleException("车牌号已存在: " + plate);
        }
        return vehicles.save(new Vehicle(UUID.randomUUID().toString(), request.ownerName().trim(),
            plate, request.brand().trim(), request.model().trim(), request.mileage()));
    }

    @Transactional(readOnly = true)
    public List<Vehicle> findAll() {
        return vehicles.findAllByActiveTrueOrderByCreatedAtDesc();
    }

    @Transactional(readOnly = true)
    public Vehicle findById(String id) {
        return vehicles.findByIdAndActiveTrue(id)
            .orElseThrow(() -> new ResourceNotFoundException("车辆不存在: " + id));
    }

    @Transactional
    public void archive(String id) {
        Vehicle vehicle = findById(id);
        try {
            if (workOrderClient.hasActiveOrders(id)) {
                throw new BusinessRuleException("车辆存在活跃工单，不能删除");
            }
        } catch (FeignException exception) {
            throw new DependencyUnavailableException("工单服务不可用，无法确认车辆是否可删除");
        }
        vehicle.archive();
        vehicles.save(vehicle);
    }

    private String normalize(String plate) {
        return plate.trim().replace(" ", "").toUpperCase(Locale.ROOT);
    }
}
