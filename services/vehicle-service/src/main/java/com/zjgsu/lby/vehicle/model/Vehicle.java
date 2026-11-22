package com.zjgsu.lby.vehicle.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;

@Entity
@Table(name = "vehicles", uniqueConstraints = @UniqueConstraint(name = "uk_vehicles_plate_number", columnNames = "plate_number"))
public class Vehicle {
    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;
    @Column(name = "owner_name", length = 100, nullable = false)
    private String ownerName;
    @Column(name = "plate_number", length = 32, nullable = false)
    private String plateNumber;
    @Column(length = 64, nullable = false)
    private String brand;
    @Column(length = 64, nullable = false)
    private String model;
    @Column(nullable = false)
    private int mileage;
    @Column(nullable = false, columnDefinition = "boolean default true")
    private boolean active = true;
    @Column(name = "deleted_at")
    private Instant deletedAt;
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Vehicle() {
    }

    public Vehicle(String id, String ownerName, String plateNumber, String brand, String model, int mileage) {
        this.id = id;
        this.ownerName = ownerName;
        this.plateNumber = plateNumber;
        this.brand = brand;
        this.model = model;
        this.mileage = mileage;
        this.createdAt = Instant.now();
    }

    public void archive() {
        if (active) {
            active = false;
            deletedAt = Instant.now();
        }
    }

    public String getId() { return id; }
    public String getOwnerName() { return ownerName; }
    public String getPlateNumber() { return plateNumber; }
    public String getBrand() { return brand; }
    public String getModel() { return model; }
    public int getMileage() { return mileage; }
    public boolean isActive() { return active; }
    public Instant getDeletedAt() { return deletedAt; }
    public Instant getCreatedAt() { return createdAt; }
}
