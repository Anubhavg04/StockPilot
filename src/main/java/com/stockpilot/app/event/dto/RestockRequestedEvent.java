package com.stockpilot.app.event.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.EventStream;
import com.stockpilot.app.supplier.entity.Supplier;
import java.time.Instant;
import java.util.UUID;

/**
 * A restock is needed for a product that has fallen to or below its reorder
 * level, addressed at the supplier on the product record. This is the terminal
 * event of the low-stock chain: it is consumed for dispatch (email/webhook in a
 * later phase) and does not itself produce further events.
 *
 * <p>{@code supplierId} is null when the product has no supplier assigned — the
 * shortage is still worth raising, it simply cannot be routed automatically.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record RestockRequestedEvent(
        String eventId,
        Instant occurredAt,
        Long productId,
        String productSku,
        String productName,
        Long warehouseId,
        String warehouseCode,
        int availableQuantity,
        int reorderLevel,
        int suggestedQuantity,
        Long supplierId,
        String supplierName,
        String supplierEmail,
        String supplierContactPerson,
        String triggeredByEventId) implements DomainEvent {

    /**
     * Builds the request from the detected shortage plus the product's supplier.
     * The reorder quantity rule is deliberately simple — top the row back up to
     * twice the reorder level, at least one unit — so that filling the request
     * does not immediately re-trigger the same alert. A real procurement policy
     * would weigh supplier lead time and demand velocity; that belongs in the
     * analytics phase, not in a notification consumer.
     */
    public static RestockRequestedEvent from(LowStockDetectedEvent trigger, Supplier supplier) {
        int suggested = Math.max((trigger.reorderLevel() * 2) - trigger.availableQuantity(), 1);
        return new RestockRequestedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                trigger.productId(),
                trigger.productSku(),
                trigger.productName(),
                trigger.warehouseId(),
                trigger.warehouseCode(),
                trigger.availableQuantity(),
                trigger.reorderLevel(),
                suggested,
                supplier != null ? supplier.getId() : null,
                supplier != null ? supplier.getName() : null,
                supplier != null ? supplier.getEmail() : null,
                supplier != null ? supplier.getContactPerson() : null,
                trigger.eventId());
    }

    @Override
    @JsonProperty("eventType")
    public String eventType() {
        return "supplier.restock-requested";
    }

    /** Keyed by supplier so all restock requests for one supplier stay ordered. */
    @Override
    @JsonIgnore
    public String partitionKey() {
        return supplierId != null ? "supplier-" + supplierId : "product-" + productId;
    }

    @Override
    @JsonIgnore
    public EventStream stream() {
        return EventStream.NOTIFICATIONS;
    }

    @JsonIgnore
    public boolean isRoutable() {
        return supplierId != null;
    }
}
