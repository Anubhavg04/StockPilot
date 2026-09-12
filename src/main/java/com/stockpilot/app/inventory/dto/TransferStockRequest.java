package com.stockpilot.app.inventory.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Move units of a product from one warehouse to another (atomic). */
public record TransferStockRequest(
        @NotNull Long productId,
        @NotNull Long sourceWarehouseId,
        @NotNull Long targetWarehouseId,
        @NotNull @Min(1) Integer quantity,
        @Size(max = 300) String note) {
}
