package com.stockpilot.app.event.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.EventStream;
import java.time.Instant;
import java.util.UUID;

/**
 * A stock movement took a product at a warehouse from above its reorder level to
 * at or below it. Derived downstream from {@link StockChangedEvent} rather than
 * raised by the inventory module itself: whether a stock level is "low" is a
 * reporting concern, not a constraint on the movement that caused it, so it must
 * never be able to fail or slow down the transaction that moved the stock.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LowStockDetectedEvent(
        String eventId,
        Instant occurredAt,
        Long productId,
        String productSku,
        String productName,
        Long warehouseId,
        String warehouseCode,
        int availableQuantity,
        int reorderLevel,
        String triggeredByEventId) implements DomainEvent {

    public static LowStockDetectedEvent from(StockChangedEvent source) {
        return new LowStockDetectedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                source.productId(),
                source.productSku(),
                source.productName(),
                source.warehouseId(),
                source.warehouseCode(),
                source.availableAfter(),
                source.reorderLevel(),
                source.eventId());
    }

    /** How many units short of the reorder level this row now is. */
    @JsonIgnore
    public int shortfall() {
        return Math.max(0, reorderLevel - availableQuantity);
    }

    @Override
    @JsonProperty("eventType")
    public String eventType() {
        return "inventory.low-stock-detected";
    }

    @Override
    @JsonIgnore
    public String partitionKey() {
        return productId + "-" + warehouseId;
    }

    @Override
    @JsonIgnore
    public EventStream stream() {
        return EventStream.NOTIFICATIONS;
    }
}
