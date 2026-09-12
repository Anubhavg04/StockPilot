package com.stockpilot.app.order.dto;

import jakarta.validation.constraints.Size;

/** Optional reason supplied when cancelling an order. */
public record CancelOrderRequest(@Size(max = 300) String reason) {
}
