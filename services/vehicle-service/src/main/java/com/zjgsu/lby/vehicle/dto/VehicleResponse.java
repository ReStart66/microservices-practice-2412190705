package com.zjgsu.lby.vehicle.dto;

import com.zjgsu.lby.vehicle.model.Vehicle;
import java.time.Instant;

public record VehicleResponse(String id, String ownerName, String plateNumber,
                              String brand, String model, int mileage, boolean active,
                              Instant deletedAt, Instant createdAt) {
    public static VehicleResponse from(Vehicle vehicle) {
        return new VehicleResponse(vehicle.getId(), vehicle.getOwnerName(), vehicle.getPlateNumber(),
            vehicle.getBrand(), vehicle.getModel(), vehicle.getMileage(), vehicle.isActive(),
            vehicle.getDeletedAt(), vehicle.getCreatedAt());
    }
}
