package com.stockpilot.app.inventory.dto;

import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.inventory.entity.InventoryTransaction;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
import java.time.Instant;

public record InventoryTransactionResponse(
        Long id,
        Long inventoryId,
        Long productId,
        String productSku,
        Long warehouseId,
        String warehouseCode,
        InventoryTransactionType type,
        int quantityChange,
        int availableAfter,
        int reservedAfter,
        String referenceType,
        Long referenceId,
        String note,
        Long performedByUserId,
        Instant createdAt) {

    public static InventoryTransactionResponse from(InventoryTransaction txn) {
        Inventory inventory = txn.getInventory();
        return new InventoryTransactionResponse(
                txn.getId(),
                inventory.getId(),
                inventory.getProduct().getId(),
                inventory.getProduct().getSku(),
                inventory.getWarehouse().getId(),
                inventory.getWarehouse().getCode(),
                txn.getType(),
                txn.getQuantityChange(),
                txn.getAvailableAfter(),
                txn.getReservedAfter(),
                txn.getReferenceType(),
                txn.getReferenceId(),
                txn.getNote(),
                txn.getPerformedByUserId(),
                txn.getCreatedAt());
    }
}
