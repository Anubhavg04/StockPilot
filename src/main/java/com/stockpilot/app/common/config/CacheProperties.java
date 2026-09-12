package com.stockpilot.app.common.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Per-cache TTLs (seconds) for the Redis cache manager. Reference data that
 * changes rarely (categories, suppliers, warehouses) is held longer than stock
 * levels, which change constantly and are therefore given a short TTL so a
 * missed eviction can only ever serve slightly stale data for seconds.
 */
@Getter
@Setter
@ConfigurationProperties(prefix = "stockpilot.cache.ttl")
public class CacheProperties {

    private long productSeconds = 300;
    private long categorySeconds = 600;
    private long supplierSeconds = 600;
    private long warehouseSeconds = 600;
    private long inventorySeconds = 30;
}
