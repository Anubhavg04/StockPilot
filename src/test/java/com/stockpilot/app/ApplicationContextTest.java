package com.stockpilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.stockpilot.app.support.AbstractIntegrationTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.CacheManager;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

/**
 * Guards the test environment itself: the context must start, and it must start
 * without Redis so the rest of the suite is genuinely infrastructure-free.
 */
class ApplicationContextTest extends AbstractIntegrationTest {

    @Test
    @DisplayName("application context starts with the JPA schema created")
    void contextLoads() {
        assertThat(userRepository.count()).isZero();
        assertThat(productRepository.count()).isZero();
    }

    @Test
    @DisplayName("caching falls back to the in-memory manager when Redis is disabled")
    void usesInMemoryCacheManagerWhenRedisDisabled() {
        CacheManager manager = cacheManager;
        assertThat(manager).isInstanceOf(ConcurrentMapCacheManager.class);
        assertThat(manager.getCacheNames())
                .contains("productById", "categoryById", "supplierById", "warehouseById", "inventoryByProduct");
    }
}
