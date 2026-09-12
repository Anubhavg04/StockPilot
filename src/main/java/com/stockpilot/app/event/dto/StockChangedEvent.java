package com.stockpilot.app.event.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.EventStream;
import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.inventory.entity.InventoryTransaction;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
import com.stockpilot.app.product.entity.Product;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Stock for one (product, warehouse) row changed. This single event carries
 * every movement in the system — receipt, adjustment, transfer, reservation,
 * release and issue — with the reason in {@link #movementType()} and a precise
 * {@link #eventType()} on the wire ({@code inventory.reserved},
 * {@code inventory.released}, {@code inventory.issued}, …). Six separate records
 * with identical fields would add no information.
 *
 * <p>The quantities here are the <em>result</em> of a committed transaction, not
 * an instruction: consumers must never re-apply them. {@link #availableBefore()}
 * is included so a consumer can tell whether this movement crossed the reorder
 * threshold rather than merely sitting below it.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record StockChangedEvent(
        String eventId,
        Instant occurredAt,
        Long inventoryId,
        Long productId,
        String productSku,
        String productName,
        Long warehouseId,
        String warehouseCode,
        InventoryTransactionType movementType,
        int quantityChange,
        int availableBefore,
        int availableAfter,
        int reservedAfter,
        int reorderLevel,
        boolean productActive,
        String referenceType,
        Long referenceId,
        Long performedByUserId) implements DomainEvent {

    /**
     * Built from the ledger entry that was just written, so the event and the
     * audit trail can never disagree about what happened.
     */
    public static StockChangedEvent of(InventoryTransaction txn, int availableBefore) {
        Inventory inventory = txn.getInventory();
        Product product = inventory.getProduct();
        return new StockChangedEvent(
                UUID.randomUUID().toString(),
                Instant.now().truncatedTo(ChronoUnit.MILLIS),
                inventory.getId(),
                product.getId(),
                product.getSku(),
                product.getName(),
                inventory.getWarehouse().getId(),
                inventory.getWarehouse().getCode(),
                txn.getType(),
                txn.getQuantityChange(),
                availableBefore,
                txn.getAvailableAfter(),
                txn.getReservedAfter(),
                product.getReorderLevel(),
                product.isActive(),
                txn.getReferenceType(),
                txn.getReferenceId(),
                txn.getPerformedByUserId());
    }

    /**
     * True when this movement took the row from above its reorder level to at or
     * below it. Only the crossing is interesting: a warehouse that is already
     * below the threshold would otherwise raise an alert on every movement.
     */
    @JsonIgnore
    public boolean crossedReorderLevel() {
        return productActive && availableBefore > reorderLevel && availableAfter <= reorderLevel;
    }

    @Override
    @JsonProperty("eventType")
    public String eventType() {
        String suffix = switch (movementType) {
            case RECEIPT -> "received";
            case ADJUSTMENT -> "adjusted";
            case TRANSFER_OUT -> "transferred-out";
            case TRANSFER_IN -> "transferred-in";
            case RESERVATION -> "reserved";
            case RELEASE -> "released";
            case ISSUE -> "issued";
        };
        return "inventory." + suffix;
    }

    /**
     * Keyed by the stock row so that every movement for one product at one
     * warehouse lands on the same partition and is consumed in order.
     */
    @Override
    @JsonIgnore
    public String partitionKey() {
        return productId + "-" + warehouseId;
    }

    @Override
    @JsonIgnore
    public EventStream stream() {
        return EventStream.INVENTORY;
    }
}
