package com.stockpilot.app.order.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/** Payload to create an order fulfilled from a single warehouse. */
public record CreateOrderRequest(
        @NotNull Long warehouseId,
        @Size(max = 200) String customerName,
        @Size(max = 500) String notes,
        @NotEmpty @Valid List<OrderItemRequest> items) {
}
