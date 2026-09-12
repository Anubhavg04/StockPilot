package com.stockpilot.app.event.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.stockpilot.app.event.DomainEvent;
import com.stockpilot.app.event.EventStream;
import com.stockpilot.app.order.entity.Order;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A new order has been persisted in {@code CREATED} state. No stock has been
 * touched at this point — reservation happens on confirmation.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record OrderCreatedEvent(
        String eventId,
        Instant occurredAt,
        Long orderId,
        String orderNumber,
        Long warehouseId,
        String warehouseCode,
        String customerName,
        BigDecimal totalAmount,
        int lineCount,
        Long createdByUserId) implements DomainEvent {

    public static OrderCreatedEvent of(Order order) {
        return new OrderCreatedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                order.getId(),
                order.getOrderNumber(),
                order.getWarehouse().getId(),
                order.getWarehouse().getCode(),
                order.getCustomerName(),
                order.getTotalAmount(),
                order.getItems().size(),
                order.getCreatedByUserId());
    }

    @Override
    @JsonProperty("eventType")
    public String eventType() {
        return "order.created";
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
