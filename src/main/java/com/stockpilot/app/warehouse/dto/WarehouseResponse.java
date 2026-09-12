package com.stockpilot.app.warehouse.dto;

import com.stockpilot.app.warehouse.entity.Warehouse;
import java.time.Instant;

public record WarehouseResponse(
        Long id,
        String code,
        String name,
        String address,
        String city,
        String country,
        boolean active,
        Instant createdAt,
        Instant updatedAt) {

    public static WarehouseResponse from(Warehouse warehouse) {
        return new WarehouseResponse(
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                warehouse.getAddress(),
                warehouse.getCity(),
                warehouse.getCountry(),
                warehouse.isActive(),
                warehouse.getCreatedAt(),
                warehouse.getUpdatedAt());
    }
}
