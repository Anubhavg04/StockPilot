package com.stockpilot.app.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.inventory.dto.AdjustStockRequest;
import com.stockpilot.app.inventory.dto.ReceiveStockRequest;
import com.stockpilot.app.inventory.dto.TransferStockRequest;
import com.stockpilot.app.inventory.entity.Inventory;
import com.stockpilot.app.inventory.entity.InventoryTransaction;
import com.stockpilot.app.inventory.entity.InventoryTransactionType;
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
 * Stock movements over HTTP: receive, adjust and transfer, plus the ledger
 * entries each one must leave behind and the failure modes that must not move
 * any stock at all.
 */
class InventoryOperationsIntegrationTest extends AbstractIntegrationTest {

    private String token;
    private Category category;
    private Product product;
    private Warehouse main;
    private Warehouse overflow;

    @BeforeEach
    void fixtures() {
        User manager = createUser(Role.WAREHOUSE_MANAGER);
        token = tokenFor(manager);
        category = createCategory();
        product = createProduct(category, new BigDecimal("20.00"), 5, true);
        main = createWarehouse();
        overflow = createWarehouse();
    }

    private void receive(int quantity) throws Exception {
        receive(main, quantity).andExpect(status().isOk());
    }

    private ResultActions receive(Warehouse warehouse, int quantity) throws Exception {        return mockMvc.perform(post("/api/inventory/receive")
                .header("Authorization", bearer(token))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json(new ReceiveStockRequest(product.getId(), warehouse.getId(), quantity, "delivery"))));
    }

    private Inventory row(Warehouse warehouse) {
        return inventoryRepository.findByProductIdAndWarehouseId(product.getId(), warehouse.getId())
                .orElseThrow();
    }

    /** Ledger entry types in insertion order, so assertions can be exact. */
    private List<InventoryTransactionType> ledgerTypes() {
        return inventoryTransactionRepository.findAll(Sort.by("id")).stream()
                .map(InventoryTransaction::getType)
                .toList();
    }

    // ---- receive ------------------------------------------------------------

    @Test
    @DisplayName("receive creates the stock row and records a RECEIPT ledger entry")
    void receiveCreatesRowAndLedgerEntry() throws Exception {
        receive(main, 40)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(product.getId()))
                .andExpect(jsonPath("$.productSku").value(product.getSku()))
                .andExpect(jsonPath("$.warehouseCode").value(main.getCode()))
                .andExpect(jsonPath("$.availableQuantity").value(40))
                .andExpect(jsonPath("$.reservedQuantity").value(0))
                .andExpect(jsonPath("$.totalQuantity").value(40))
                .andExpect(jsonPath("$.reorderLevel").value(5))
                .andExpect(jsonPath("$.lowStock").value(false));

        assertThat(inventoryRepository.count()).isEqualTo(1);
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);

        mockMvc.perform(get("/api/inventory/transactions/product/" + product.getId())
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].type").value("RECEIPT"))
                .andExpect(jsonPath("$.content[0].quantityChange").value(40))
                .andExpect(jsonPath("$.content[0].availableAfter").value(40))
                .andExpect(jsonPath("$.content[0].referenceType").value("MANUAL"))
                .andExpect(jsonPath("$.content[0].note").value("delivery"));
    }

    @Test
    @DisplayName("repeated receives accumulate on the same row and append to the ledger")
    void repeatedReceivesAccumulate() throws Exception {
        receive(10);
        receive(15);
        receive(5);

        assertThat(inventoryRepository.count()).isEqualTo(1);
        assertThat(row(main).getAvailableQuantity()).isEqualTo(30);
        assertThat(ledgerTypes()).hasSize(3);

        mockMvc.perform(get("/api/inventory/product/%d/warehouse/%d"
                        .formatted(product.getId(), main.getId()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(30));
    }

    @Test
    @DisplayName("receive quantities must be at least 1")
    void receiveRejectsNonPositiveQuantity() throws Exception {
        receive(main, 0).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        receive(main, -3).andExpect(status().isBadRequest());

        assertThat(inventoryRepository.count()).isZero();
    }

    @Test
    @DisplayName("receive against an unknown product returns 404 and creates nothing")
    void receiveUnknownProduct() throws Exception {
        mockMvc.perform(post("/api/inventory/receive")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new ReceiveStockRequest(999_999L, main.getId(), 5, null))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));

        assertThat(inventoryRepository.count()).isZero();
    }

    @Test
    @DisplayName("stock lookup for a product/warehouse pair with no row returns 404")
    void lookupMissingRow() throws Exception {
        mockMvc.perform(get("/api/inventory/product/%d/warehouse/%d"
                        .formatted(product.getId(), main.getId()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
    }

    // ---- adjust -------------------------------------------------------------

    @Test
    @DisplayName("a negative adjustment reduces available stock and records an ADJUSTMENT")
    void negativeAdjustmentReducesStock() throws Exception {
        receive(25);

        mockMvc.perform(post("/api/inventory/adjust")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdjustStockRequest(product.getId(), main.getId(), -7, "damaged"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(18));

        assertThat(row(main).getAvailableQuantity()).isEqualTo(18);
        assertThat(ledgerTypes()).containsExactly(
                InventoryTransactionType.RECEIPT, InventoryTransactionType.ADJUSTMENT);
    }

    @Test
    @DisplayName("an adjustment that would go below zero is refused with 409 INSUFFICIENT_STOCK")
    void adjustmentBelowZeroRefused() throws Exception {
        receive(4);

        mockMvc.perform(post("/api/inventory/adjust")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdjustStockRequest(product.getId(), main.getId(), -5, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        // The refusal must leave both the row and the ledger untouched.
        assertThat(row(main).getAvailableQuantity()).isEqualTo(4);
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    @Test
    @DisplayName("a zero-delta adjustment is a validation error, not a no-op")
    void zeroAdjustmentRejected() throws Exception {
        receive(4);

        mockMvc.perform(post("/api/inventory/adjust")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new AdjustStockRequest(product.getId(), main.getId(), 0, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    // ---- transfer -----------------------------------------------------------

    @Test
    @DisplayName("transfer moves stock between warehouses and writes both ledger legs")
    void transferMovesStock() throws Exception {
        receive(30);

        mockMvc.perform(post("/api/inventory/transfer")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new TransferStockRequest(product.getId(), main.getId(),
                                overflow.getId(), 12, "rebalance"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.source.warehouseId").value(main.getId()))
                .andExpect(jsonPath("$.source.availableQuantity").value(18))
                .andExpect(jsonPath("$.target.warehouseId").value(overflow.getId()))
                .andExpect(jsonPath("$.target.availableQuantity").value(12));

        assertThat(row(main).getAvailableQuantity()).isEqualTo(18);
        assertThat(row(overflow).getAvailableQuantity()).isEqualTo(12);
        // Nothing is created or destroyed: the total is conserved.
        assertThat(row(main).getTotalQuantity() + row(overflow).getTotalQuantity()).isEqualTo(30);
        assertThat(ledgerTypes()).containsExactlyInAnyOrder(
                InventoryTransactionType.RECEIPT,
                InventoryTransactionType.TRANSFER_OUT,
                InventoryTransactionType.TRANSFER_IN);
    }

    @Test
    @DisplayName("transferring more than is available is refused and moves nothing")
    void transferInsufficientStock() throws Exception {
        receive(5);

        mockMvc.perform(post("/api/inventory/transfer")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new TransferStockRequest(product.getId(), main.getId(),
                                overflow.getId(), 6, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(row(main).getAvailableQuantity()).isEqualTo(5);
        assertThat(inventoryRepository.findByProductIdAndWarehouseId(product.getId(), overflow.getId()))
                .as("the target row must not be created by a failed transfer")
                .isEmpty();
        assertThat(ledgerTypes()).containsExactly(InventoryTransactionType.RECEIPT);
    }

    @Test
    @DisplayName("transferring from a warehouse with no stock row is refused")
    void transferFromEmptyWarehouse() throws Exception {
        mockMvc.perform(post("/api/inventory/transfer")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new TransferStockRequest(product.getId(), main.getId(),
                                overflow.getId(), 1, null))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSUFFICIENT_STOCK"));

        assertThat(inventoryRepository.count()).isZero();
    }

    @Test
    @DisplayName("source and target warehouse must differ")
    void transferToSameWarehouseRejected() throws Exception {
        receive(10);

        mockMvc.perform(post("/api/inventory/transfer")
                        .header("Authorization", bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(new TransferStockRequest(product.getId(), main.getId(),
                                main.getId(), 1, null))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));

        assertThat(row(main).getAvailableQuantity()).isEqualTo(10);
    }

    // ---- queries ------------------------------------------------------------

    @Test
    @DisplayName("low-stock lists only active products at or below their reorder level")
    void lowStockHonoursReorderLevel() throws Exception {
        Product scarce = createProduct(category, new BigDecimal("9.00"), 10, true);
        Product plentiful = createProduct(category, new BigDecimal("9.00"), 2, true);
        Product retired = createProduct(category, new BigDecimal("9.00"), 10, false);
        Long userId = userRepository.findAll().get(0).getId();

        stockOnHand(scarce.getId(), main.getId(), 10, userId);      // exactly at the level -> low
        stockOnHand(plentiful.getId(), main.getId(), 10, userId);    // above the level -> not low
        stockOnHand(retired.getId(), main.getId(), 1, userId);       // low, but inactive -> excluded

        mockMvc.perform(get("/api/inventory/low-stock").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].productId").value(scarce.getId()))
                .andExpect(jsonPath("$.content[0].lowStock").value(true));
    }

    @Test
    @DisplayName("inventory list filters by product and by warehouse")
    void inventoryListFilters() throws Exception {
        Product other = createProduct(category);
        Long userId = userRepository.findAll().get(0).getId();
        stockOnHand(product.getId(), main.getId(), 5, userId);
        stockOnHand(product.getId(), overflow.getId(), 7, userId);
        stockOnHand(other.getId(), main.getId(), 9, userId);

        mockMvc.perform(get("/api/inventory").header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(3));

        mockMvc.perform(get("/api/inventory").param("productId", String.valueOf(product.getId()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));

        mockMvc.perform(get("/api/inventory")
                        .param("productId", String.valueOf(product.getId()))
                        .param("warehouseId", String.valueOf(main.getId()))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content", hasSize(1)))
                .andExpect(jsonPath("$.content[0].availableQuantity").value(5));
    }

    @Test
    @DisplayName("the per-row ledger endpoint returns that row's entries only")
    void ledgerForSingleRow() throws Exception {
        receive(10);
        receive(overflow, 3).andExpect(status().isOk());
        long mainRowId = row(main).getId();

        mockMvc.perform(get("/api/inventory/%d/transactions".formatted(mainRowId))
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].inventoryId").value(mainRowId))
                .andExpect(jsonPath("$.content[0].warehouseCode").value(main.getCode()));

        mockMvc.perform(get("/api/inventory/transactions/product/" + product.getId())
                        .header("Authorization", bearer(token)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(2));
    }

    @Test
    @DisplayName("the ledger records who performed the movement")
    void ledgerRecordsActor() throws Exception {
        Long actorId = userRepository.findAll().get(0).getId();
        receive(6);

        assertThat(inventoryTransactionRepository.findAll())
                .singleElement()
                .satisfies(txn -> assertThat(txn.getPerformedByUserId()).isEqualTo(actorId));
    }
}
