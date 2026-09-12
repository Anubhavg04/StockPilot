package com.stockpilot.app.supplier.service;

import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.DuplicateResourceException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.supplier.dto.SupplierRequest;
import com.stockpilot.app.supplier.dto.SupplierResponse;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import com.stockpilot.app.supplier.repository.SupplierRepository;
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
 * Business logic for supplier master data.
 *
 * <p>Mutations evict {@link CacheConfig#PRODUCT_BY_ID} in full because
 * {@code ProductResponse} embeds the supplier name.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SupplierService {

    private final SupplierRepository supplierRepository;

    @Transactional
    public Supplier create(SupplierRequest request) {
        String name = request.name().trim();
        if (supplierRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("Supplier", "name", name);
        }
        Supplier supplier = Supplier.builder()
                .name(name)
                .contactPerson(request.contactPerson())
                .email(request.email())
                .phone(request.phone())
                .address(request.address())
                .status(SupplierStatus.ACTIVE)
                .build();
        return supplierRepository.save(supplier);
    }

    @Transactional(readOnly = true)
    public Supplier getById(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", id));
    }

    /**
     * Cached single-supplier read. The body runs only on a cache miss, so the
     * debug line below doubles as miss instrumentation.
     */
    @Cacheable(cacheNames = CacheConfig.SUPPLIER_BY_ID, key = "#id")
    @Transactional(readOnly = true)
    public SupplierResponse getResponse(Long id) {
        log.debug("Cache miss for supplier {} - loading from database", id);
        return SupplierResponse.from(getById(id));
    }

    @Transactional(readOnly = true)
    public Page<Supplier> list(SupplierStatus status, String search, Pageable pageable) {
        String q = StringUtils.hasText(search) ? search.trim() : null;
        return supplierRepository.search(status, q, pageable);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.SUPPLIER_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, allEntries = true)
    })
    @Transactional
    public Supplier update(Long id, SupplierRequest request) {
        Supplier supplier = getById(id);
        String name = request.name().trim();
        supplierRepository.findByNameIgnoreCase(name)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new DuplicateResourceException("Supplier", "name", name);
                });
        supplier.setName(name);
        supplier.setContactPerson(request.contactPerson());
        supplier.setEmail(request.email());
        supplier.setPhone(request.phone());
        supplier.setAddress(request.address());
        return supplierRepository.save(supplier);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.SUPPLIER_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, allEntries = true)
    })
    @Transactional
    public Supplier updateStatus(Long id, SupplierStatus status) {
        Supplier supplier = getById(id);
        supplier.setStatus(status);
        return supplierRepository.save(supplier);
    }
}
