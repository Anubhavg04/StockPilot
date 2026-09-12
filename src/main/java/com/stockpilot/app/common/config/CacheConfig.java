package com.stockpilot.app.common.config;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.fasterxml.jackson.annotation.PropertyAccessor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.jsontype.impl.LaissezFaireSubTypeValidator;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import java.time.Duration;
import java.util.Map;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;

/**
 * Cache configuration. When {@code stockpilot.redis.enabled=true} a
 * {@link RedisCacheManager} with per-cache TTLs is used; otherwise the app
 * falls back to an in-memory {@link ConcurrentMapCacheManager} so it runs with
 * only a database (no Redis dependency). The {@code @Cacheable} call sites are
 * identical either way — only the backing store changes.
 *
 * <p>Only single-entity reads are cached. Paginated list endpoints are
 * deliberately <em>not</em> cached: the key would have to include every filter
 * combination (giving a poor hit rate) and {@code Page} does not round-trip
 * cleanly through JSON. Values cached here are immutable DTOs, never JPA
 * entities, so nothing detached or lazily-initialised is ever stored.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    /** Cache names, referenced from {@code @Cacheable}/{@code @CacheEvict}. */
    public static final String PRODUCT_BY_ID = "productById";
    public static final String CATEGORY_BY_ID = "categoryById";
    public static final String SUPPLIER_BY_ID = "supplierById";
    public static final String WAREHOUSE_BY_ID = "warehouseById";
    /** Keyed by {@code "<productId>-<warehouseId>"}. */
    public static final String INVENTORY_BY_PRODUCT = "inventoryByProduct";

    @Bean
    @ConditionalOnProperty(name = "stockpilot.redis.enabled", havingValue = "true")
    public CacheManager redisCacheManager(RedisConnectionFactory connectionFactory,
                                          CacheProperties props) {
        GenericJackson2JsonRedisSerializer serializer =
                new GenericJackson2JsonRedisSerializer(redisObjectMapper());

        RedisCacheConfiguration base = RedisCacheConfiguration.defaultCacheConfig()
                .disableCachingNullValues()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer));

        Map<String, RedisCacheConfiguration> perCache = Map.of(
                PRODUCT_BY_ID, base.entryTtl(Duration.ofSeconds(props.getProductSeconds())),
                CATEGORY_BY_ID, base.entryTtl(Duration.ofSeconds(props.getCategorySeconds())),
                SUPPLIER_BY_ID, base.entryTtl(Duration.ofSeconds(props.getSupplierSeconds())),
                WAREHOUSE_BY_ID, base.entryTtl(Duration.ofSeconds(props.getWarehouseSeconds())),
                INVENTORY_BY_PRODUCT, base.entryTtl(Duration.ofSeconds(props.getInventorySeconds())));

        return RedisCacheManager.builder(connectionFactory)
                .cacheDefaults(base.entryTtl(Duration.ofSeconds(props.getProductSeconds())))
                .withInitialCacheConfigurations(perCache)
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "stockpilot.redis.enabled", havingValue = "false", matchIfMissing = true)
    public CacheManager inMemoryCacheManager() {
        return new ConcurrentMapCacheManager(
                PRODUCT_BY_ID, CATEGORY_BY_ID, SUPPLIER_BY_ID, WAREHOUSE_BY_ID, INVENTORY_BY_PRODUCT);
    }

    /**
     * ObjectMapper that preserves type info so cached DTOs round-trip through
     * JSON. {@code NON_FINAL} is sufficient even though the DTOs are records:
     * the serializer's declared root type is {@code Object}, so the concrete
     * {@code @class} is always written for the cached value itself.
     */
    private ObjectMapper redisObjectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        mapper.setVisibility(PropertyAccessor.ALL, JsonAutoDetect.Visibility.ANY);
        mapper.activateDefaultTyping(LaissezFaireSubTypeValidator.instance,
                ObjectMapper.DefaultTyping.NON_FINAL);
        return mapper;
    }
}
