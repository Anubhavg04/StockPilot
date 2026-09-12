package com.stockpilot.app.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.stockpilot.app.inventory.dto.AdjustStockRequest;
import com.stockpilot.app.inventory.dto.ReceiveStockRequest;
import com.stockpilot.app.inventory.dto.TransferStockRequest;
import com.stockpilot.app.order.dto.CreateOrderRequest;
import com.stockpilot.app.order.dto.OrderItemRequest;
import com.stockpilot.app.product.dto.CategoryRequest;
import com.stockpilot.app.product.dto.CreateProductRequest;
import com.stockpilot.app.product.dto.UpdateProductRequest;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.supplier.dto.SupplierRequest;
import com.stockpilot.app.supplier.dto.UpdateSupplierStatusRequest;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import com.stockpilot.app.support.AbstractIntegrationTest;
import com.stockpilot.app.user.dto.CreateUserRequest;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.warehouse.dto.WarehouseRequest;
import com.stockpilot.app.warehouse.entity.Warehouse;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Role-based access control, asserted as a role × endpoint matrix.
 *
 * <p>A denied role must get exactly 403. A permitted role must get anything
 * <em>other</em> than 401/403 — the concrete outcome (201, 404, 400 …) is the
 * business layer's concern and is covered by the module tests. Using a
 * deliberately missing id for path-variable endpoints makes this precise: a 404
 * proves authorization passed and the handler actually ran.
 */
class RbacIntegrationTest extends AbstractIntegrationTest {

    private static final long MISSING_ID = 999_999L;

    private final Map<Role, String> tokens = new EnumMap<>(Role.class);

    private String token(Role role) {
        return tokens.computeIfAbsent(role, this::tokenFor);
    }

    private void assertAccess(HttpMethod method, String path, Object body, Role... allowedRoles) throws Exception {
        Set<Role> allowed = EnumSet.copyOf(List.of(allowedRoles));
        for (Role role : Role.values()) {
            MockHttpServletRequestBuilder builder = request(method, path)
                    .header("Authorization", bearer(token(role)));
            if (body != null) {
                builder.contentType(MediaType.APPLICATION_JSON).content(json(body));
            }
            int actual = mockMvc.perform(builder).andReturn().getResponse().getStatus();
            if (allowed.contains(role)) {
                assertThat(actual)
                        .as("%s %s must be permitted for %s", method, path, role)
                        .isNotIn(401, 403);
            } else {
                assertThat(actual)
                        .as("%s %s must be denied for %s", method, path, role)
                        .isEqualTo(403);
            }
        }
    }

    private void assertRequiresAuthentication(HttpMethod method, String path) throws Exception {
        mockMvc.perform(request(method, path).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    @DisplayName("product writes are ADMIN-only; reads are open to every authenticated role")
    void productRbac() throws Exception {
        Category category = createCategory();
        Product product = createProduct(category);

        CreateProductRequest create = new CreateProductRequest(
                "RBAC-%d".formatted(nextSequence()), "Widget", null, new BigDecimal("5.00"), 1,
                category.getId(), null);

        assertAccess(HttpMethod.GET, "/api/products", null, Role.values());
        assertAccess(HttpMethod.GET, "/api/products/" + product.getId(), null, Role.values());
        assertAccess(HttpMethod.POST, "/api/products", create, Role.ADMIN);
        assertAccess(HttpMethod.PUT, "/api/products/" + MISSING_ID, create, Role.ADMIN);
        assertAccess(HttpMethod.PATCH, "/api/products/" + MISSING_ID,
                new UpdateProductRequest("x", null, null, null, null, null, null), Role.ADMIN);
        assertAccess(HttpMethod.DELETE, "/api/products/" + MISSING_ID, null, Role.ADMIN);
    }

    @Test
    @DisplayName("category writes are ADMIN-only")
    void categoryRbac() throws Exception {
        CategoryRequest body = new CategoryRequest("Cat %d".formatted(nextSequence()), null);

        assertAccess(HttpMethod.GET, "/api/categories", null, Role.values());
        assertAccess(HttpMethod.POST, "/api/categories", body, Role.ADMIN);
        assertAccess(HttpMethod.PUT, "/api/categories/" + MISSING_ID, body, Role.ADMIN);
        assertAccess(HttpMethod.DELETE, "/api/categories/" + MISSING_ID, null, Role.ADMIN);
    }

    @Test
    @DisplayName("supplier writes are ADMIN-only")
    void supplierRbac() throws Exception {
        SupplierRequest body = new SupplierRequest("Sup %d".formatted(nextSequence()), null, null, null, null);

        assertAccess(HttpMethod.GET, "/api/suppliers", null, Role.values());
        assertAccess(HttpMethod.POST, "/api/suppliers", body, Role.ADMIN);
        assertAccess(HttpMethod.PUT, "/api/suppliers/" + MISSING_ID, body, Role.ADMIN);
        assertAccess(HttpMethod.PATCH, "/api/suppliers/" + MISSING_ID + "/status",
                new UpdateSupplierStatusRequest(SupplierStatus.INACTIVE), Role.ADMIN);
    }

    @Test
    @DisplayName("warehouse writes are ADMIN-only")
    void warehouseRbac() throws Exception {
        int n = nextSequence();
        WarehouseRequest body = new WarehouseRequest("RB-%d".formatted(n), "WH " + n, null, null, null);

        assertAccess(HttpMethod.GET, "/api/warehouses", null, Role.values());
        assertAccess(HttpMethod.POST, "/api/warehouses", body, Role.ADMIN);
        assertAccess(HttpMethod.PUT, "/api/warehouses/" + MISSING_ID, body, Role.ADMIN);
        assertAccess(HttpMethod.DELETE, "/api/warehouses/" + MISSING_ID, null, Role.ADMIN);
    }

    @Test
    @DisplayName("stock movements are limited to ADMIN and WAREHOUSE_MANAGER")
    void inventoryRbac() throws Exception {
        Category category = createCategory();
        Product product = createProduct(category);
        Warehouse source = createWarehouse();
        Warehouse target = createWarehouse();

        assertAccess(HttpMethod.GET, "/api/inventory", null, Role.values());
        assertAccess(HttpMethod.GET, "/api/inventory/low-stock", null, Role.values());
        assertAccess(HttpMethod.POST, "/api/inventory/receive",
                new ReceiveStockRequest(product.getId(), source.getId(), 5, null),
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
        assertAccess(HttpMethod.POST, "/api/inventory/adjust",
                new AdjustStockRequest(product.getId(), source.getId(), 1, null),
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
        assertAccess(HttpMethod.POST, "/api/inventory/transfer",
                new TransferStockRequest(product.getId(), source.getId(), target.getId(), 1, null),
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
    }

    @Test
    @DisplayName("sales roles own order creation/confirm/cancel; warehouse roles own fulfilment")
    void orderRbac() throws Exception {
        Category category = createCategory();
        Product product = createProduct(category);
        Warehouse warehouse = createWarehouse();
        CreateOrderRequest create = new CreateOrderRequest(warehouse.getId(), "Acme", null,
                List.of(new OrderItemRequest(product.getId(), 1)));

        assertAccess(HttpMethod.GET, "/api/orders", null, Role.values());
        assertAccess(HttpMethod.POST, "/api/orders", create, Role.ADMIN, Role.SALES_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/confirm".formatted(MISSING_ID), null,
                Role.ADMIN, Role.SALES_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/cancel".formatted(MISSING_ID), null,
                Role.ADMIN, Role.SALES_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/process".formatted(MISSING_ID), null,
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/pack".formatted(MISSING_ID), null,
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/ship".formatted(MISSING_ID), null,
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
        assertAccess(HttpMethod.POST, "/api/orders/%d/deliver".formatted(MISSING_ID), null,
                Role.ADMIN, Role.WAREHOUSE_MANAGER);
    }

    @Test
    @DisplayName("the whole user-administration API is ADMIN-only, reads included")
    void userAdministrationRbac() throws Exception {
        assertAccess(HttpMethod.GET, "/api/users", null, Role.ADMIN);
        assertAccess(HttpMethod.GET, "/api/users/" + MISSING_ID, null, Role.ADMIN);
        assertAccess(HttpMethod.POST, "/api/users",
                new CreateUserRequest("New Person", "rbac%d@stockpilot.test".formatted(nextSequence()),
                        "Passw0rd!", Role.WAREHOUSE_MANAGER),
                Role.ADMIN);
    }

    @Test
    @DisplayName("every business endpoint rejects anonymous callers with 401, not 403")
    void anonymousAccessRejected() throws Exception {
        assertRequiresAuthentication(HttpMethod.GET, "/api/products");
        assertRequiresAuthentication(HttpMethod.POST, "/api/products");
        assertRequiresAuthentication(HttpMethod.GET, "/api/inventory");
        assertRequiresAuthentication(HttpMethod.POST, "/api/inventory/receive");
        assertRequiresAuthentication(HttpMethod.GET, "/api/orders");
        assertRequiresAuthentication(HttpMethod.GET, "/api/users");
    }
}
