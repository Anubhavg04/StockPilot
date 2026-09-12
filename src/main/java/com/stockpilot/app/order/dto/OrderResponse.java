package com.stockpilot.app.order.dto;

import com.stockpilot.app.order.entity.Order;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.warehouse.entity.Warehouse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Full order view including line items. Built inside an open persistence context. */
public record OrderResponse(
        Long id,
        String orderNumber,
        OrderStatus status,
        Long warehouseId,
        String warehouseCode,
        String warehouseName,
        String customerName,
        String notes,
        BigDecimal totalAmount,
        Long createdByUserId,
        Instant shippedAt,
        Instant deliveredAt,
        Instant cancelledAt,
        String cancelReason,
        List<OrderItemResponse> items,
        Instant createdAt,
        Instant updatedAt) {

    public static OrderResponse from(Order order) {
        Warehouse warehouse = order.getWarehouse();
        List<OrderItemResponse> items = order.getItems().stream()
                .map(OrderItemResponse::from)
                .toList();
        return new OrderResponse(
                order.getId(),
                order.getOrderNumber(),
                order.getStatus(),
                warehouse.getId(),
                warehouse.getCode(),
                warehouse.getName(),
                order.getCustomerName(),
                order.getNotes(),
                order.getTotalAmount(),
                order.getCreatedByUserId(),
                order.getShippedAt(),
                order.getDeliveredAt(),
                order.getCancelledAt(),
                order.getCancelReason(),
                items,
                order.getCreatedAt(),
                order.getUpdatedAt());
    }
}
