package com.stockpilot.app.warehouse.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Create/update payload for a warehouse. */
public record WarehouseRequest(
        @NotBlank @Size(max = 40) String code,
        @NotBlank @Size(max = 150) String name,
        @Size(max = 400) String address,
        @Size(max = 100) String city,
        @Size(max = 100) String country) {
}
