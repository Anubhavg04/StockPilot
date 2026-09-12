package com.stockpilot.app.order.controller;

import com.stockpilot.app.auth.security.SecurityUtils;
import com.stockpilot.app.common.response.PageResponse;
import com.stockpilot.app.common.util.PageableBuilder;
import com.stockpilot.app.order.dto.CancelOrderRequest;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderResponse;
import com.stockpilot.app.order.dto.OrderSummaryResponse;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.order.service.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/orders")
@RequiredArgsConstructor
@Tag(name = "Orders")
public class OrderController {

    private final OrderService orderService;

    @GetMapping
    @Operation(summary = "List orders (filter by status/warehouse/creator, search by order number)")
    public PageResponse<OrderSummaryResponse> list(
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Long warehouseId,
            @RequestParam(required = false) Long createdBy,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "createdAt") String sort,
            @RequestParam(defaultValue = "desc") String direction) {
        Pageable pageable = PageableBuilder.of(page, size, sort, direction);
        return PageResponse.from(orderService.list(status, warehouseId, createdBy, search, pageable));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get an order with its line items")
    public OrderResponse get(@PathVariable Long id) {
        return orderService.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('ADMIN','SALES_MANAGER')")
    @Operation(summary = "Create an order (status CREATED; no stock reserved yet)")
    public OrderResponse create(@Valid @RequestBody CreateOrderRequest request) {
        return orderService.create(request, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAnyRole('ADMIN','SALES_MANAGER')")
    @Operation(summary = "Confirm an order and reserve stock")
    public OrderResponse confirm(@PathVariable Long id) {
        return orderService.confirm(id, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/process")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Move a confirmed order into processing")
    public OrderResponse process(@PathVariable Long id) {
        return orderService.process(id, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/pack")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Mark an order as packed")
    public OrderResponse pack(@PathVariable Long id) {
        return orderService.pack(id, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/ship")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Ship an order (issues reserved stock out of on-hand)")
    public OrderResponse ship(@PathVariable Long id) {
        return orderService.ship(id, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/deliver")
    @PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_MANAGER')")
    @Operation(summary = "Mark a shipped order as delivered")
    public OrderResponse deliver(@PathVariable Long id) {
        return orderService.deliver(id, SecurityUtils.getCurrentUserId());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('ADMIN','SALES_MANAGER')")
    @Operation(summary = "Cancel an order (releases any reserved stock)")
    public OrderResponse cancel(@PathVariable Long id,
                                @Valid @RequestBody(required = false) CancelOrderRequest request) {
        String reason = request == null ? null : request.reason();
        return orderService.cancel(id, reason, SecurityUtils.getCurrentUserId());
    }
}
