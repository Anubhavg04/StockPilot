package com.stockpilot.app.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.stockpilot.app.auth.repository.RefreshTokenRepository;
import com.stockpilot.app.auth.security.JwtService;
import com.stockpilot.app.inventory.repository.InventoryRepository;
import com.stockpilot.app.inventory.repository.InventoryTransactionRepository;
import com.stockpilot.app.inventory.service.InventoryService;
import com.stockpilot.app.order.repository.OrderRepository;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.product.repository.CategoryRepository;
import com.stockpilot.app.product.repository.ProductRepository;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import com.stockpilot.app.supplier.repository.SupplierRepository;
import com.stockpilot.app.user.entity.Role;
import com.stockpilot.app.user.entity.User;
import com.stockpilot.app.user.repository.UserRepository;
import com.stockpilot.app.user.service.UserService;
import com.stockpilot.app.warehouse.entity.Warehouse;
import com.stockpilot.app.warehouse.repository.WarehouseRepository;
import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Shared setup for the HTTP-level integration tests: a full application context
 * against in-memory H2, MockMvc wired through the real security filter chain,
 * and a clean database plus clean caches before every test.
 *
 * <p>Deliberately <em>not</em> {@code @Transactional}. Several behaviours under
 * test depend on real transaction boundaries — {@code Propagation.MANDATORY}
 * inventory calls enlisting in the order transaction, rollback of a failed
 * order confirmation, and the optimistic-lock retry loop starting a fresh
 * transaction per attempt. A test-managed transaction would mask all three, so
 * isolation is achieved by truncating between tests instead.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class AbstractIntegrationTest {

    /** Makes generated emails/SKUs/codes unique across the whole suite. */
    private static final AtomicInteger SEQUENCE = new AtomicInteger();

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected CacheManager cacheManager;
    @Autowired protected JwtService jwtService;
    @Autowired protected UserService userService;
    @Autowired protected InventoryService inventoryService;

    @Autowired protected UserRepository userRepository;
    @Autowired protected RefreshTokenRepository refreshTokenRepository;
    @Autowired protected CategoryRepository categoryRepository;
    @Autowired protected ProductRepository productRepository;
    @Autowired protected SupplierRepository supplierRepository;
    @Autowired protected WarehouseRepository warehouseRepository;
    @Autowired protected InventoryRepository inventoryRepository;
    @Autowired protected InventoryTransactionRepository inventoryTransactionRepository;
    @Autowired protected OrderRepository orderRepository;

    /**
     * Wipes all state in foreign-key-safe order and clears every cache. The
     * cache clear matters: the in-memory cache manager lives for the whole
     * (reused) application context, so a DTO cached by one test would otherwise
     * leak into the next one.
     */
    @BeforeEach
    void resetState() {
        inventoryTransactionRepository.deleteAll();
        orderRepository.deleteAll();
        inventoryRepository.deleteAll();
        productRepository.deleteAll();
        categoryRepository.deleteAll();
        supplierRepository.deleteAll();
        warehouseRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        userRepository.deleteAll();
        clearCaches();
    }

    protected void clearCaches() {
        for (String name : cacheManager.getCacheNames()) {
            Cache cache = cacheManager.getCache(name);
            if (cache != null) {
                cache.clear();
            }
        }
    }

    protected static int nextSequence() {
        return SEQUENCE.incrementAndGet();
    }

    protected String json(Object body) throws Exception {
        return objectMapper.writeValueAsString(body);
    }

    protected String bearer(String token) {
        return "Bearer " + token;
    }

    // ---- fixtures -----------------------------------------------------------

    protected User createUser(Role role) {
        return userService.create("Test " + role, "user%d@stockpilot.test".formatted(nextSequence()),
                "Passw0rd!", role);
    }

    /** A valid access token for a freshly created user in the given role. */
    protected String tokenFor(Role role) {
        return jwtService.generateAccessToken(createUser(role));
    }

    protected String tokenFor(User user) {
        return jwtService.generateAccessToken(user);
    }

    protected Category createCategory() {
        return createCategory("Category " + nextSequence());
    }

    protected Category createCategory(String name) {
        return categoryRepository.save(Category.builder().name(name).active(true).build());
    }

    protected Supplier createSupplier() {
        return supplierRepository.save(Supplier.builder()
                .name("Supplier " + nextSequence())
                .status(SupplierStatus.ACTIVE)
                .build());
    }

    protected Warehouse createWarehouse() {
        return createWarehouse(true);
    }

    protected Warehouse createWarehouse(boolean active) {
        int n = nextSequence();
        return warehouseRepository.save(Warehouse.builder()
                .code("WH-%d".formatted(n))
                .name("Warehouse " + n)
                .city("Testville")
                .country("Testland")
                .active(active)
                .build());
    }

    protected Product createProduct(Category category) {
        return createProduct(category, new BigDecimal("10.00"), 5, true);
    }

    protected Product createProduct(Category category, BigDecimal unitPrice, int reorderLevel, boolean active) {
        int n = nextSequence();
        return productRepository.save(Product.builder()
                .sku("SKU-%d".formatted(n))
                .name("Product " + n)
                .unitPrice(unitPrice)
                .reorderLevel(reorderLevel)
                .category(category)
                .active(active)
                .build());
    }

    /** Puts stock on hand using the real receive path, then clears caches. */
    protected void stockOnHand(Long productId, Long warehouseId, int quantity, Long userId) {
        inventoryService.receive(
                new com.stockpilot.app.inventory.dto.ReceiveStockRequest(
                        productId, warehouseId, quantity, "fixture"),
                userId);
        clearCaches();
    }
}
