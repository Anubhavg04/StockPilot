package com.stockpilot.app.inventory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Adjust available stock by a signed delta (positive to add, negative to remove),
 * e.g. after a physical count or a write-off. The resulting quantity may not go
 * below zero.
 */
public record AdjustStockRequest(
        @NotNull Long productId,
        @NotNull Long warehouseId,
        @NotNull Integer quantityChange,
        @Size(max = 300) String note) {
}
