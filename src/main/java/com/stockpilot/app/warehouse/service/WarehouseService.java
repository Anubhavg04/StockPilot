package com.stockpilot.app.warehouse.service;

import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.DuplicateResourceException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.warehouse.dto.WarehouseRequest;
import com.stockpilot.app.warehouse.dto.WarehouseResponse;
import com.stockpilot.app.warehouse.entity.Warehouse;
import com.stockpilot.app.warehouse.repository.WarehouseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

/**
 * Business logic for warehouse master data.
 *
 * <p>Mutations evict {@link CacheConfig#INVENTORY_BY_PRODUCT} in full because
 * {@code InventoryResponse} embeds the warehouse code and name.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WarehouseService {

    private final WarehouseRepository warehouseRepository;

    @Transactional
    public Warehouse create(WarehouseRequest request) {
        String code = request.code().trim();
        if (warehouseRepository.existsByCodeIgnoreCase(code)) {
            throw new DuplicateResourceException("Warehouse", "code", code);
        }
        Warehouse warehouse = Warehouse.builder()
                .code(code)
                .name(request.name().trim())
                .address(request.address())
                .city(request.city())
                .country(request.country())
                .active(true)
                .build();
        return warehouseRepository.save(warehouse);
    }

    @Transactional(readOnly = true)
    public Warehouse getById(Long id) {
        return warehouseRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse", "id", id));
    }

    /**
     * Cached single-warehouse read. The body runs only on a cache miss, so the
     * debug line below doubles as miss instrumentation.
     */
    @Cacheable(cacheNames = CacheConfig.WAREHOUSE_BY_ID, key = "#id")
    @Transactional(readOnly = true)
    public WarehouseResponse getResponse(Long id) {
        log.debug("Cache miss for warehouse {} - loading from database", id);
        return WarehouseResponse.from(getById(id));
    }

    @Transactional(readOnly = true)
    public Page<Warehouse> list(Boolean active, String search, Pageable pageable) {
        String q = StringUtils.hasText(search) ? search.trim() : null;
        return warehouseRepository.search(active, q, pageable);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.WAREHOUSE_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, allEntries = true)
    })
    @Transactional
    public Warehouse update(Long id, WarehouseRequest request) {
        Warehouse warehouse = getById(id);
        String code = request.code().trim();
        warehouseRepository.findByCodeIgnoreCase(code)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new DuplicateResourceException("Warehouse", "code", code);
                });
        warehouse.setCode(code);
        warehouse.setName(request.name().trim());
        warehouse.setAddress(request.address());
        warehouse.setCity(request.city());
        warehouse.setCountry(request.country());
        return warehouseRepository.save(warehouse);
    }

    /** Soft-disables the warehouse; existing inventory rows are preserved. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.WAREHOUSE_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, allEntries = true)
    })
    @Transactional
    public Warehouse setActive(Long id, boolean active) {
        Warehouse warehouse = getById(id);
        warehouse.setActive(active);
        return warehouseRepository.save(warehouse);
    }
}
