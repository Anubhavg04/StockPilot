package com.stockpilot.app.order.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** One requested line of an order. */
public record OrderItemRequest(
        @NotNull Long productId,
        @NotNull @Min(1) Integer quantity) {
}
