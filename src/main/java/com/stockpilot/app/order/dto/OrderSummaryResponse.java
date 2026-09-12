package com.stockpilot.app.order.dto;

import com.stockpilot.app.order.entity.Order;
import com.stockpilot.app.order.entity.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;

/** Lightweight order view for list endpoints (no line items loaded). */
public record OrderSummaryResponse(
        Long id,
        String orderNumber,
        OrderStatus status,
        Long warehouseId,
        String warehouseName,
        String customerName,
        BigDecimal totalAmount,
        Long createdByUserId,
        Instant createdAt) {

    public static OrderSummaryResponse from(Order order) {
        return new OrderSummaryResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                order.getWarehouse().getId(),
                order.getWarehouse().getName(),
                order.getCustomerName(),
                order.getTotalAmount(),
                order.getCreatedByUserId(),
                order.getCreatedAt());
    }
}
