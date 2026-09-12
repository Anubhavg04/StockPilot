package com.stockpilot.app.event.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.EventStream;
import com.stockpilot.app.order.entity.Order;
import com.stockpilot.app.order.entity.OrderStatus;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

/**
 * An order moved from one status to another. One event type covers the whole
 * lifecycle rather than six near-identical records; the concrete transition is
 * carried in {@link #newStatus()} and surfaced on the wire as a precise
 * {@link #eventType()} ({@code order.confirmed}, {@code order.shipped}, …), so
 * consumers can filter without inspecting the payload shape.
 *
 * <p>The stock side effects of the transition (reserve on confirm, issue on
 * ship, release on cancel) have already been applied and committed by the
 * synchronous transaction. This event exists for downstream work only.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderStatusChangedEvent(
        String eventId,
        Instant occurredAt,
        Long orderId,
        String orderNumber,
        OrderStatus previousStatus,
        OrderStatus newStatus,
        Long warehouseId,
        String customerName,
        String reason,
        Long changedByUserId) implements DomainEvent {

    public static OrderStatusChangedEvent of(Order order, OrderStatus previousStatus, Long userId) {
        return new OrderStatusChangedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                order.getId(),
                order.getOrderNumber(),
                previousStatus,
                order.getStatus(),
                order.getWarehouse().getId(),
                order.getCustomerName(),
                order.getCancelReason(),
                userId);
    }

    @Override
    @JsonProperty("eventType")
    public String eventType() {
        return "order." + newStatus.name().toLowerCase(Locale.ROOT);
    }

    @Override
    @JsonIgnore
    public String partitionKey() {
        return String.valueOf(orderId);
    }

    @Override
    @JsonIgnore
    public EventStream stream() {
        return EventStream.ORDERS;
    }
}
