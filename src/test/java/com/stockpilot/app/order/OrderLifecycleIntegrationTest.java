package com.stockpilot.app.order;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.inventory.entity.InventoryTransaction;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
import com.stockpilot.app.order.dto.CancelOrderRequest;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderItemRequest;
import com.stockpilot.app.order.entity.OrderStatus;
import com.stockpilot.app.product.dto.UpdateProductRequest;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import com.stockpilot.app.warehouse.entity.Warehouse;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Sort;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The order state machine end to end, including the inventory side effects that
 * must be atomic with each transition: reserve on CONFIRMED, issue on SHIPPED,
 * release on CANCELLED from a reservation-holding state.
 *
 * <p>Everything runs as ADMIN because that role spans both the sales and the
 * warehouse halves of the lifecycle; who may call what is covered by
 * {@code RbacIntegrationTest}.
 */
class OrderLifecycleIntegrationTest extends AbstractIntegrationTest {

    private String token;
    private Long userId;
    private Category category;
    private Product product;
    private Warehouse warehouse;

    @BeforeEach
    void fixtures() {
        User admin = createUser(Role.ADMIN);
        token = tokenFor(admin);
        userId = admin.getId();
        category = createCategory();
        product = createProduct(category, new BigDecimal("20.00"), 5, true);
        warehouse = createWarehouse();
    }

    private CreateOrderRequest orderFor(int quantity) {
        return new CreateOrderRequest(warehouse.getId(), "Acme Ltd", "leave at reception",
                List.of(new OrderItemRequest(product.getId(), quantity)));
    }

    private ResultActions createOrder(CreateOrderRequest request) throws Exception {
        return mockMvc.perform(post("/api/orders")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(request)));
    }

    private long createdOrderId(CreateOrderRequest request) throws Exception {
        String body = createOrder(request).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("id").asLong();
    }

    private ResultActions transition(long orderId, String action) throws Exception {
        return mockMvc.perform(post("/api/orders/%d/%s".formatted(orderId, action))
                .header("Authorization", bearer(token)));
    }

    private Inventory stock() {
        return inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                .orElseThrow();
    }

    private void assertStock(int available, int reserved) {
        Inventory row = stock();
        assertThat(row.getAvailableQuantity()).as("available").isEqualTo(available);
        assertThat(row.getReservedQuantity()).as("reserved").isEqualTo(reserved);
    }

    private OrderStatus statusOf(long orderId) {
        return orderRepository.findById(orderId).orElseThrow().getStatus();
    }

    /** Ledger entry types in insertion order, so assertions can be exact. */
    private List<InventoryTransactionType> ledgerTypes() {
        return inventoryTransactionRepository.findAll(Sort.by("id")).stream()
                .map(InventoryTransaction::getType)
                .toList();
    }

    // ---- creation -----------------------------------------------------------

    @Test
    @DisplayName("order creation snapshots price and name per line and totals them")
    void createSnapshotsPrices() throws Exception {
        createOrder(orderFor(3))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderNumber", matchesPattern("^ORD-[0-9A-F]{8}$")))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.warehouseCode").value(warehouse.getCode()))
                .andExpect(jsonPath("$.customerName").value("Acme Ltd"))
                .andExpect(jsonPath("$.createdByUserId").value(userId))
                .andExpect(jsonPath("$.totalAmount").value(60.00))
                .andExpect(jsonPath("$.items", hasSize(1)))
                .andExpect(jsonPath("$.items[0].productSku").value(product.getSku()))
                .andExpect(jsonPath("$.items[0].productName").value(product.getName()))
                .andExpect(jsonPath("$.items[0].quantity").value(3))
                .andExpect(jsonPath("$.items[0].unitPrice").value(20.00))
                .andExpect(jsonPath("$.items[0].subtotal").value(60.00));
    }

    @Test
    @DisplayName("creating an order does not reserve stock; only confirmation does")
    void createDoesNotTouchStock() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 50, userId);

        createOrder(orderFor(10)).andExpect(status().isCreated());

        assertStock(50, 0);
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    @Test
    @DisplayName("a later price change does not rewrite an existing order")
    void priceSnapshotIsImmutable() throws Exception {
        long orderId = createdOrderId(orderFor(2));

        mockMvc.perform(patch("/api/products/" + product.getId())
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new UpdateProductRequest("Renamed Widget", null,
                                new BigDecimal("99.00"), null, null, null, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unitPrice").value(99.00));

        mockMvc.perform(get("/api/orders/" + orderId).header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(40.00))
                .andExpect(jsonPath("$.items[0].unitPrice").value(20.00))
                .andExpect(jsonPath("$.items[0].productName").value(product.getName()));
    }

    @Test
    @DisplayName("the same product twice in one order is rejected")
    void duplicateOrderLineRejected() throws Exception {
        createOrder(new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 1),
                        new OrderItemRequest(product.getId(), 2))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("orders cannot be raised for an inactive product or an inactive warehouse")
    void inactiveReferencesRejected() throws Exception {
        Product retired = createProduct(category, new BigDecimal("5.00"), 1, false);
        Warehouse closed = createWarehouse(false);

        createOrder(new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(retired.getId(), 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        createOrder(new CreateOrderRequest(closed.getId(), "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 1))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("unknown warehouse or product on an order returns 404")
    void unknownReferencesRejected() throws Exception {
        createOrder(new CreateOrderRequest(999_999L, "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 1))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        createOrder(new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(999_999L, 1))))
                .andExpect(status().isNotFound());

        assertThat(orderRepository.count()).isZero();
    }

    @Test
    @DisplayName("an order must have at least one line with a positive quantity")
    void orderPayloadValidation() throws Exception {
        createOrder(new CreateOrderRequest(warehouse.getId(), "Acme", null, List.of()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        createOrder(new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 0))))
                .andExpect(status().isBadRequest());

        createOrder(new CreateOrderRequest(null, "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 1))))
                .andExpect(status().isBadRequest());

        assertThat(orderRepository.count()).isZero();
    }

    // ---- happy path ---------------------------------------------------------

    @Test
    @DisplayName("full lifecycle moves stock from available to reserved to issued")
    void fullLifecycle() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 100, userId);
        long orderId = createdOrderId(orderFor(10));

        transition(orderId, "confirm").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
        assertStock(90, 10);

        transition(orderId, "process").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));
        assertStock(90, 10);

        transition(orderId, "pack").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PACKED"));
        assertStock(90, 10);

        transition(orderId, "ship").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.shippedAt").isNotEmpty());
        // Shipping issues the reserved units out of on-hand entirely.
        assertStock(90, 0);
        assertThat(stock().getTotalQuantity()).isEqualTo(90);

        transition(orderId, "deliver").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveredAt").isNotEmpty());
        assertStock(90, 0);

        assertThat(ledgerTypes()).containsExactly(
                InventoryTransactionType.RECEIPT,
                InventoryTransactionType.RESERVATION,
                InventoryTransactionType.ISSUE);
    }

    // ---- illegal transitions ------------------------------------------------

    @Test
    @DisplayName("skipping a step is refused with 409 INVALID_STATE_TRANSITION")
    void illegalTransitionsRefused() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 20, userId);
        long orderId = createdOrderId(orderFor(2));

        // CREATED cannot jump straight to fulfilment.
        transition(orderId, "process").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        transition(orderId, "ship").andExpect(status().isConflict());
        transition(orderId, "deliver").andExpect(status().isConflict());
        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.CREATED);
        assertStock(20, 0);

        transition(orderId, "confirm").andExpect(status().isOk());
        // CONFIRMED cannot be confirmed again, nor skip to PACKED.
        transition(orderId, "confirm").andExpect(status().isConflict());
        transition(orderId, "pack").andExpect(status().isConflict());
        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.CONFIRMED);
        // The rejected calls must not have reserved twice.
        assertStock(18, 2);
    }

    @Test
    @DisplayName("a delivered order is terminal")
    void deliveredIsTerminal() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 10, userId);
        long orderId = createdOrderId(orderFor(1));
        for (String action : new String[]{"confirm", "process", "pack", "ship", "deliver"}) {
            transition(orderId, action).andExpect(status().isOk());
        }

        transition(orderId, "cancel").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));
        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.DELIVERED);
    }

    @Test
    @DisplayName("a shipped order can no longer be cancelled")
    void shippedCannotBeCancelled() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 10, userId);
        long orderId = createdOrderId(orderFor(4));
        for (String action : new String[]{"confirm", "process", "pack", "ship"}) {
            transition(orderId, action).andExpect(status().isOk());
        }
        assertStock(6, 0);

        mockMvc.perform(post("/api/orders/%d/cancel".formatted(orderId))
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CancelOrderRequest("customer changed their mind"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVALID_STATE_TRANSITION"));

        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.SHIPPED);
        // Issued stock must not be resurrected by a failed cancellation.
        assertStock(6, 0);
    }

    @Test
    @DisplayName("transitioning an unknown order returns 404")
    void unknownOrderTransition() throws Exception {
        transition(999_999L, "confirm").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    // ---- cancellation -------------------------------------------------------

    @Test
    @DisplayName("cancelling a confirmed order returns the reserved units to available")
    void cancelReleasesReservation() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 30, userId);
        long orderId = createdOrderId(orderFor(12));
        transition(orderId, "confirm").andExpect(status().isOk());
        assertStock(18, 12);

        mockMvc.perform(post("/api/orders/%d/cancel".formatted(orderId))
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new CancelOrderRequest("out of budget"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.cancelReason").value("out of budget"))
                .andExpect(jsonPath("$.cancelledAt").isNotEmpty());

        assertStock(30, 0);
        assertThat(ledgerTypes()).containsExactly(
                InventoryTransactionType.RECEIPT,
                InventoryTransactionType.RESERVATION,
                InventoryTransactionType.RELEASE);
    }

    @Test
    @DisplayName("cancelling a never-confirmed order leaves stock untouched")
    void cancelBeforeConfirmDoesNotTouchStock() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 30, userId);
        long orderId = createdOrderId(orderFor(12));

        transition(orderId, "cancel").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        assertStock(30, 0);
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    @Test
    @DisplayName("cancelling from PACKED also releases the reservation")
    void cancelFromPackedReleases() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 25, userId);
        long orderId = createdOrderId(orderFor(5));
        for (String action : new String[]{"confirm", "process", "pack"}) {
            transition(orderId, action).andExpect(status().isOk());
        }
        assertStock(20, 5);

        transition(orderId, "cancel").andExpect(status().isOk());
        assertStock(25, 0);
    }

    // ---- insufficient stock -------------------------------------------------

    @Test
    @DisplayName("confirming without enough stock fails and leaves the order in CREATED")
    void confirmWithInsufficientStock() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 5, userId);
        long orderId = createdOrderId(orderFor(10));

        transition(orderId, "confirm").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.CREATED);
        assertStock(5, 0);
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    @Test
    @DisplayName("confirming with no stock row at all fails cleanly")
    void confirmWithNoStockRow() throws Exception {
        long orderId = createdOrderId(orderFor(1));

        transition(orderId, "confirm").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.CREATED);
        assertThat(inventoryRepository.count()).isZero();
    }

    @Test
    @DisplayName("a multi-line confirmation is all-or-nothing across items")
    void multiLineConfirmationIsAtomic() throws Exception {
        Product second = createProduct(category, new BigDecimal("7.50"), 2, true);
        stockOnHand(product.getId(), warehouse.getId(), 100, userId);
        stockOnHand(second.getId(), warehouse.getId(), 1, userId);

        long orderId = createdOrderId(new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 5),
                        new OrderItemRequest(second.getId(), 4))));

        transition(orderId, "confirm").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(statusOf(orderId)).isEqualTo(OrderStatus.CREATED);
        // The first line must not stay reserved after the second line failed.
        assertStock(100, 0);
        assertThat(inventoryRepository
                .findByProductIdAndWarehouseId(second.getId(), warehouse.getId()).orElseThrow()
                .getAvailableQuantity()).isEqualTo(1);
        assertThat(ledgerTypes())
                .containsExactly(InventoryTransactionType.RECEIPT, InventoryTransactionType.RECEIPT);
    }

    // ---- queries ------------------------------------------------------------

    @Test
    @DisplayName("order list filters by status, warehouse and order number")
    void orderListFilters() throws Exception {
        stockOnHand(product.getId(), warehouse.getId(), 50, userId);
        long confirmed = createdOrderId(orderFor(1));
        transition(confirmed, "confirm").andExpect(status().isOk());
        long draft = createdOrderId(orderFor(2));
        String draftNumber = orderRepository.findById(draft).orElseThrow().getOrderNumber();

        mockMvc.perform(get("/api/orders").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/orders").param("status", "CONFIRMED")
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].id").value(confirmed));

        mockMvc.perform(get("/api/orders").param("warehouseId", String.valueOf(warehouse.getId()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/orders").param("search", draftNumber)
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].orderNumber").value(draftNumber));

        mockMvc.perform(get("/api/orders").param("createdBy", String.valueOf(userId))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("fetching an unknown order returns 404")
    void unknownOrder() throws Exception {
        mockMvc.perform(get("/api/orders/999999").header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }
}
