package com.stockpilot.app.order.service;

import com.stockpilot.app.common.exception.InvalidStateTransitionException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.common.exception.ValidationException;
import com.stockpilot.app.event.DomainEventEmitter;
import com.stockpilot.app.event.dto.OrderCreatedEvent;
import com.stockpilot.app.event.dto.OrderStatusChangedEvent;
import com.stockpilot.app.inventory.service.InventoryOperationService;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderResponse;
import com.stockpilot.app.order.entity.Order;
import com.stockpilot.app.order.entity.OrderItem;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.order.repository.OrderRepository;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.product.service.ProductService;
import com.stockpilot.app.warehouse.entity.Warehouse;
import com.stockpilot.app.warehouse.service.WarehouseService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Single-attempt, transactional order mutations (create + state transitions).
 * Inventory reservations/issues/releases are performed via
 * {@link InventoryOperationService} MANDATORY methods, so they enlist in this
 * transaction and are atomic with the order state change. Optimistic-lock
 * conflicts (order {@code @Version} or inventory {@code @Version}) propagate to
 * the caller ({@link OrderService}), which retries the whole operation.
 */
@Service
@RequiredArgsConstructor
public class OrderOperationService {

    private static final String ORDER_REFERENCE = "ORDER";
    private static final int ORDER_NUMBER_ATTEMPTS = 5;

    private final OrderRepository orderRepository;
    private final ProductService productService;
    private final WarehouseService warehouseService;
    private final InventoryOperationService inventoryOperations;
    private final DomainEventEmitter domainEventEmitter;

    @Transactional
    public OrderResponse create(CreateOrderRequest request, Long userId) {
        Warehouse warehouse = warehouseService.getById(request.warehouseId());
        if (!warehouse.isActive()) {
            throw new ValidationException("Warehouse '%s' is not active".formatted(warehouse.getCode()));
        }
        rejectDuplicateProducts(request);

        Order order = Order.builder()
                .orderNumber(generateOrderNumber())
                .status(OrderStatus.CREATED)
                .warehouse(warehouse)
                .customerName(request.customerName())
                .notes(request.notes())
                .createdByUserId(userId)
                .totalAmount(BigDecimal.ZERO)
                .build();

        request.items().forEach(line -> {
            Product product = productService.getEntity(line.productId());
            if (!product.isActive()) {
                throw new ValidationException("Product '%s' is not active".formatted(product.getSku()));
            }
            BigDecimal unitPrice = product.getUnitPrice();
            BigDecimal subtotal = unitPrice.multiply(BigDecimal.valueOf(line.quantity()));
            OrderItem item = OrderItem.builder()
                    .product(product)
                    .productSku(product.getSku())
                    .productName(product.getName())
                    .quantity(line.quantity())
                    .unitPrice(unitPrice)
                    .subtotal(subtotal)
                    .build();
            order.addItem(item);
        });
        order.recalculateTotal();
        Order savedOrder = orderRepository.save(order);
        domainEventEmitter.emitAfterCommit(OrderCreatedEvent.of(savedOrder));
        return OrderResponse.from(savedOrder);
    }

    @Transactional
    public OrderResponse transition(Long orderId, OrderStatus target, String reason, Long userId) {
        Order order = orderRepository.findByIdWithItems(orderId)
                .orElseThrow(() -> new ResourceNotFoundException("Order", "id", orderId));
        OrderStatus current = order.getStatus();
        if (!current.canTransitionTo(target)) {
            throw new InvalidStateTransitionException(current, target);
        }
        applyStockEffects(order, current, target, userId);
        applyStatusMetadata(order, target, reason);
        order.setStatus(target);
        Order savedOrder = orderRepository.save(order);
        domainEventEmitter.emitAfterCommit(OrderStatusChangedEvent.of(savedOrder, current, userId));
        return OrderResponse.from(savedOrder);
    }

    private void applyStockEffects(Order order, OrderStatus current, OrderStatus target, Long userId) {
        Long warehouseId = order.getWarehouse().getId();
        List<OrderItem> items = order.getItems();
        switch (target) {
            case CONFIRMED -> items.forEach(item -> inventoryOperations.reserve(
                    item.getProduct().getId(), warehouseId, item.getQuantity(), order.getId(), userId));
            case SHIPPED -> items.forEach(item -> inventoryOperations.issue(
                    item.getProduct().getId(), warehouseId, item.getQuantity(), order.getId(), userId));
            case CANCELLED -> {
                if (current.holdsReservation()) {
                    items.forEach(item -> inventoryOperations.release(
                            item.getProduct().getId(), warehouseId, item.getQuantity(), order.getId(), userId));
                }
            }
            default -> {
                // PROCESSING, PACKED, DELIVERED have no stock side effects.
            }
        }
    }

    private void applyStatusMetadata(Order order, OrderStatus target, String reason) {
        Instant now = Instant.now();
        switch (target) {
            case SHIPPED -> order.setShippedAt(now);
            case DELIVERED -> order.setDeliveredAt(now);
            case CANCELLED -> {
                order.setCancelledAt(now);
                order.setCancelReason(reason);
            }
            default -> {
                // no metadata
            }
        }
    }

    private void rejectDuplicateProducts(CreateOrderRequest request) {
        Set<Long> seen = new HashSet<>();
        request.items().forEach(line -> {
            if (!seen.add(line.productId())) {
                throw new ValidationException(
                        "Duplicate product %d in order; combine into a single line".formatted(line.productId()));
            }
        });
    }

    private String generateOrderNumber() {
        for (int attempt = 0; attempt < ORDER_NUMBER_ATTEMPTS; attempt++) {
            String candidate = "ORD-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            if (!orderRepository.existsByOrderNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to generate a unique order number");
    }
}
