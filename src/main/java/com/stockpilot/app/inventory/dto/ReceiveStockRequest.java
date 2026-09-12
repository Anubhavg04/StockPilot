package com.stockpilot.app.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Receive units of a product into a warehouse (increases available stock). */
public record ReceiveStockRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull @Min(1) Integer quantity,
        @Size(max = 300) String note) {
}
