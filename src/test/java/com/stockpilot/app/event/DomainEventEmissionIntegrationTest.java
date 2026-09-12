package com.stockpilot.app.event;

import com.stockpilot.app.event.config.KafkaEventProperties;
import com.stockpilot.app.event.dto.LowStockDetectedEvent;
import com.stockpilot.app.event.dto.OrderCreatedEvent;
import com.stockpilot.app.event.dto.OrderStatusChangedEvent;
import com.stockpilot.app.event.dto.RestockRequestedEvent;
import com.stockpilot.app.event.dto.StockChangedEvent;
import com.stockpilot.app.inventory.dto.AdjustStockRequest;
import com.stockpilot.app.inventory.dto.ReceiveStockRequest;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
import com.stockpilot.app.inventory.service.InventoryService;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderItemRequest;
import com.stockpilot.app.order.dto.OrderResponse;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.order.service.OrderService;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import com.stockpilot.app.warehouse.entity.Warehouse;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;

import static org.assertj.core.api.Assertions.assertThat;

@RecordApplicationEvents
class DomainEventEmissionIntegrationTest extends AbstractIntegrationTest {

    @Autowired private OrderService orderService;
    @Autowired private InventoryService inventoryService;
    @Autowired private KafkaEventProperties kafkaEventProperties;
    @Autowired private ApplicationEvents events;

    @Test
    @DisplayName("Inventory receive and adjust emit StockChangedEvent after commit")
    void inventoryMutationsEmitStockChangedEvent() {
        User manager = createUser(Role.WAREHOUSE_MANAGER);
        Category category = createCategory();
        Product product = createProduct(category, new BigDecimal("25.00"), 10, true);
        Warehouse warehouse = createWarehouse();

        // 1. Receive stock
        inventoryService.receive(
                new ReceiveStockRequest(product.getId(), warehouse.getId(), 50, "Initial batch"),
                manager.getId());

        List<StockChangedEvent> stockEvents = events.stream(StockChangedEvent.class).toList();
        assertThat(stockEvents).hasSize(1);
        StockChangedEvent receiveEvent = stockEvents.get(0);
        assertThat(receiveEvent.productId()).isEqualTo(product.getId());
        assertThat(receiveEvent.warehouseId()).isEqualTo(warehouse.getId());
        assertThat(receiveEvent.movementType()).isEqualTo(InventoryTransactionType.RECEIPT);
        assertThat(receiveEvent.quantityChange()).isEqualTo(50);
        assertThat(receiveEvent.availableBefore()).isEqualTo(0);
        assertThat(receiveEvent.availableAfter()).isEqualTo(50);
        assertThat(receiveEvent.stream()).isEqualTo(EventStream.INVENTORY);
        assertThat(receiveEvent.eventType()).isEqualTo("inventory.received");

        // 2. Adjust stock
        inventoryService.adjust(
                new AdjustStockRequest(product.getId(), warehouse.getId(), -10, "Damaged in transit"),
                manager.getId());

        List<StockChangedEvent> updatedStockEvents = events.stream(StockChangedEvent.class).toList();
        assertThat(updatedStockEvents).hasSize(2);
        StockChangedEvent adjustEvent = updatedStockEvents.get(1);
        assertThat(adjustEvent.movementType()).isEqualTo(InventoryTransactionType.ADJUSTMENT);
        assertThat(adjustEvent.quantityChange()).isEqualTo(-10);
        assertThat(adjustEvent.availableBefore()).isEqualTo(50);
        assertThat(adjustEvent.availableAfter()).isEqualTo(40);
        assertThat(adjustEvent.eventType()).isEqualTo("inventory.adjusted");
    }

    @Test
    @DisplayName("Order creation and confirmation emit OrderCreatedEvent, OrderStatusChangedEvent and StockChangedEvent")
    void orderLifecycleEmitsDomainEvents() {
        User salesUser = createUser(Role.SALES_MANAGER);
        Category category = createCategory();
        Product product = createProduct(category, new BigDecimal("15.00"), 5, true);
        Warehouse warehouse = createWarehouse();
        stockOnHand(product.getId(), warehouse.getId(), 20, salesUser.getId());

        // 1. Create order
        CreateOrderRequest createRequest = new CreateOrderRequest(
                warehouse.getId(),
                "Acme Corp",
                "notes",
                List.of(new OrderItemRequest(product.getId(), 3)));

        OrderResponse order = orderService.create(createRequest, salesUser.getId());

        List<OrderCreatedEvent> createdEvents = events.stream(OrderCreatedEvent.class).toList();
        assertThat(createdEvents).hasSize(1);
        OrderCreatedEvent createdEvent = createdEvents.get(0);
        assertThat(createdEvent.orderId()).isEqualTo(order.id());
        assertThat(createdEvent.orderNumber()).isEqualTo(order.orderNumber());
        assertThat(createdEvent.warehouseId()).isEqualTo(warehouse.getId());
        assertThat(createdEvent.totalAmount()).isEqualByComparingTo("45.00");
        assertThat(createdEvent.stream()).isEqualTo(EventStream.ORDERS);
        assertThat(createdEvent.eventType()).isEqualTo("order.created");

        // 2. Confirm order -> transitions to CONFIRMED and reserves inventory
        orderService.confirm(order.id(), salesUser.getId());

        List<OrderStatusChangedEvent> statusEvents = events.stream(OrderStatusChangedEvent.class).toList();
        assertThat(statusEvents).hasSize(1);
        OrderStatusChangedEvent statusEvent = statusEvents.get(0);
        assertThat(statusEvent.orderId()).isEqualTo(order.id());
        assertThat(statusEvent.previousStatus()).isEqualTo(OrderStatus.CREATED);
        assertThat(statusEvent.newStatus()).isEqualTo(OrderStatus.CONFIRMED);
        assertThat(statusEvent.eventType()).isEqualTo("order.confirmed");
        assertThat(statusEvent.stream()).isEqualTo(EventStream.ORDERS);

        // Reservation stock event should have been emitted
        List<StockChangedEvent> stockEvents = events.stream(StockChangedEvent.class)
                .filter(e -> e.movementType() == InventoryTransactionType.RESERVATION)
                .toList();
        assertThat(stockEvents).hasSize(1);
        StockChangedEvent reservationEvent = stockEvents.get(0);
        assertThat(reservationEvent.quantityChange()).isEqualTo(-3);
        assertThat(reservationEvent.eventType()).isEqualTo("inventory.reserved");
    }

    @Test
    @DisplayName("Kafka topic resolution maps EventStream to configured topic names")
    void kafkaTopicResolution() {
        assertThat(kafkaEventProperties.topicFor(EventStream.ORDERS))
                .isEqualTo("stockpilot.orders");
        assertThat(kafkaEventProperties.topicFor(EventStream.INVENTORY))
                .isEqualTo("stockpilot.inventory");
        assertThat(kafkaEventProperties.topicFor(EventStream.NOTIFICATIONS))
                .isEqualTo("stockpilot.notifications");
    }

    @Test
    @DisplayName("Low stock detection correctly identifies threshold crossing")
    void lowStockDetectionLogic() {
        // Above reorder level to at/below -> true
        StockChangedEvent crossedEvent = new StockChangedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                1L, 100L, "SKU-TEST", "Test Product",
                1L, "WH-1",
                InventoryTransactionType.RESERVATION,
                -5, 12, 7, 5, 10, true, "ORDER", 50L, 1L);
        assertThat(crossedEvent.crossedReorderLevel()).isTrue();

        // Already below reorder level -> false (avoids duplicate alerts)
        StockChangedEvent alreadyLowEvent = new StockChangedEvent(
                UUID.randomUUID().toString(),
                Instant.now(),
                1L, 100L, "SKU-TEST", "Test Product",
                1L, "WH-1",
                InventoryTransactionType.RESERVATION,
                -2, 7, 5, 7, 10, true, "ORDER", 51L, 1L);
        assertThat(alreadyLowEvent.crossedReorderLevel()).isFalse();
    }

    @Test
    @DisplayName("All domain event DTOs serialize and deserialize cleanly")
    void domainEventSerialization() throws Exception {
        Supplier supplier = Supplier.builder().name("Apex Supplies").build();

        StockChangedEvent stockEvent = new StockChangedEvent(
                UUID.randomUUID().toString(), Instant.now(),
                1L, 10L, "SKU-A", "Widget A", 2L, "WH-MAIN",
                InventoryTransactionType.RECEIPT, 100, 0, 100, 0, 20, true,
                "PO", 99L, 1L);

        LowStockDetectedEvent lowStockEvent = LowStockDetectedEvent.from(stockEvent);
        RestockRequestedEvent restockEvent = RestockRequestedEvent.from(lowStockEvent, supplier);

        // Serialize and deserialize JSON
        String stockJson = objectMapper.writeValueAsString(stockEvent);
        StockChangedEvent readStock = objectMapper.readValue(stockJson, StockChangedEvent.class);
        assertThat(readStock.productSku()).isEqualTo("SKU-A");
        assertThat(readStock.quantityChange()).isEqualTo(100);

        String lowStockJson = objectMapper.writeValueAsString(lowStockEvent);
        LowStockDetectedEvent readLowStock = objectMapper.readValue(lowStockJson, LowStockDetectedEvent.class);
        assertThat(readLowStock.productSku()).isEqualTo("SKU-A");

        String restockJson = objectMapper.writeValueAsString(restockEvent);
        RestockRequestedEvent readRestock = objectMapper.readValue(restockJson, RestockRequestedEvent.class);
        assertThat(readRestock.productSku()).isEqualTo("SKU-A");
        assertThat(readRestock.supplierName()).isEqualTo("Apex Supplies");
    }
}
