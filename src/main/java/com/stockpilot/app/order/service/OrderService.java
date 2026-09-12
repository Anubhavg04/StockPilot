package com.stockpilot.app.order.service;

import com.stockpilot.app.common.concurrency.OptimisticLockingRetry;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderResponse;
import com.stockpilot.app.order.dto.OrderSummaryResponse;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.order.repository.OrderRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Public entry point for order operations and queries. State transitions and
 * creation are wrapped in {@link OptimisticLockingRetry} so a version conflict
 * on the order or on any reserved inventory row is retried at the whole-operation
 * boundary, keeping the order status and stock changes consistent.
 */
@Service
public class OrderService {

    private final OrderOperationService operations;
    private final OrderRepository orderRepository;
    private final int retryAttempts;

    public OrderService(OrderOperationService operations,
                        OrderRepository orderRepository,
                        @Value("${stockpilot.inventory.optimistic-retry-attempts:3}") int retryAttempts) {
        this.operations = operations;
        this.orderRepository = orderRepository;
        this.retryAttempts = retryAttempts;
    }

    public OrderResponse create(CreateOrderRequest request, Long userId) {
        return OptimisticLockingRetry.execute(retryAttempts, "order-create",
                () -> operations.create(request, userId));
    }

    public OrderResponse confirm(Long orderId, Long userId) {
        return transition(orderId, OrderStatus.CONFIRMED, null, userId);
    }

    public OrderResponse process(Long orderId, Long userId) {
        return transition(orderId, OrderStatus.PROCESSING, null, userId);
    }

    public OrderResponse pack(Long orderId, Long userId) {
        return transition(orderId, OrderStatus.PACKED, null, userId);
    }

    public OrderResponse ship(Long orderId, Long userId) {
        return transition(orderId, OrderStatus.SHIPPED, null, userId);
    }

    public OrderResponse deliver(Long orderId, Long userId) {
        return transition(orderId, OrderStatus.DELIVERED, null, userId);
    }

    public OrderResponse cancel(Long orderId, String reason, Long userId) {
        return transition(orderId, OrderStatus.CANCELLED, reason, userId);
    }

    private OrderResponse transition(Long orderId, OrderStatus target, String reason, Long userId) {
        return OptimisticLockingRetry.execute(retryAttempts, "order-transition-" + target,
                () -> operations.transition(orderId, target, reason, userId));
    }

    @Transactional(readOnly = true)
    public OrderResponse get(Long orderId) {
        return orderRepository.findByIdWithItems(orderId)
                .map(OrderResponse::from)
                .orElseThrow(() -> new ResourceNotFoundException("Order", "id", orderId));
    }

    @Transactional(readOnly = true)
    public Page<OrderSummaryResponse> list(OrderStatus status, Long warehouseId, Long createdBy,
                                           String search, Pageable pageable) {
        String q = StringUtils.hasText(search) ? search.trim() : null;
        return orderRepository.search(status, warehouseId, createdBy, q, pageable)
                .map(OrderSummaryResponse::from);
    }
}
