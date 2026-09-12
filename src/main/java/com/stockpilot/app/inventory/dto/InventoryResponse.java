package com.stockpilot.app.inventory.dto;

import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.warehouse.entity.Warehouse;
import java.time.Instant;

/**
 * Stock-level view model. {@code lowStock} is derived from the product's reorder
 * level. Built inside an open persistence context (reads lazy associations).
 */
public record InventoryResponse(
        Long id,
        Long productId,
        String productSku,
        String productName,
        Long warehouseId,
        String warehouseCode,
        String warehouseName,
        int availableQuantity,
        int reservedQuantity,
        int totalQuantity,
        int reorderLevel,
        boolean lowStock,
        Instant updatedAt) {

    public static InventoryResponse from(Inventory inventory) {
        Product product = inventory.getProduct();
        Warehouse warehouse = inventory.getWarehouse();
        return new InventoryResponse(
                inventory.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                inventory.getAvailableQuantity(),
                inventory.getReservedQuantity(),
                inventory.getTotalQuantity(),
                product.getReorderLevel(),
                inventory.getAvailableQuantity() <= product.getReorderLevel(),
                inventory.getUpdatedAt());
    }
}
