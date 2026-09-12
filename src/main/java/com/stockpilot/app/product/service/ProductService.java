package com.stockpilot.app.product.service;

import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.DuplicateResourceException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.product.dto.CreateProductRequest;
import com.stockpilot.app.product.dto.ProductResponse;
import com.stockpilot.app.product.dto.UpdateProductRequest;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.product.repository.CategoryRepository;
import com.stockpilot.app.product.repository.ProductRepository;
import com.stockpilot.app.product.repository.ProductSpecifications;
import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.repository.SupplierRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for products. Read methods map entities to DTOs while the
 * persistence context is open so lazy category/supplier associations resolve
 * safely. {@link #getEntity(Long)} is provided for other modules (inventory,
 * orders) that need the managed entity within their own transaction.
 *
 * <p>Only {@link #get(Long)} is cached: it returns an immutable
 * {@code ProductResponse}, whereas {@code getEntity} hands back a managed JPA
 * entity that must never be shared across transactions. Mutations additionally
 * evict {@link CacheConfig#INVENTORY_BY_PRODUCT} in full because
 * {@code InventoryResponse} embeds the product SKU, name and reorder level.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final SupplierRepository supplierRepository;

    @Transactional
    public ProductResponse create(CreateProductRequest request) {
        String sku = request.sku().trim();
        if (productRepository.existsBySkuIgnoreCase(sku)) {
            throw new DuplicateResourceException("Product", "sku", sku);
        }
        Category category = loadCategory(request.categoryId());
        Supplier supplier = loadSupplierOrNull(request.supplierId());

        Product product = Product.builder()
                .sku(sku)
                .name(request.name().trim())
                .description(request.description())
                .unitPrice(request.unitPrice())
                .reorderLevel(request.reorderLevel())
                .category(category)
                .supplier(supplier)
                .active(true)
                .build();
        return ProductResponse.from(productRepository.save(product));
    }

    /**
     * Cached single-product read. The body runs only on a cache miss, so the
     * debug line below doubles as miss instrumentation.
     */
    @Cacheable(cacheNames = CacheConfig.PRODUCT_BY_ID, key = "#id")
    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        log.debug("Cache miss for product {} - loading from database", id);
        return ProductResponse.from(getEntity(id));
    }

    /** Returns the managed entity; call within the caller's own transaction. */
    @Transactional(readOnly = true)
    public Product getEntity(Long id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product", "id", id));
    }

    @Transactional(readOnly = true)
    public Page<ProductResponse> list(String search, Long categoryId, Long supplierId,
                                      Boolean active, Pageable pageable) {
        Specification<Product> spec = ProductSpecifications.build(search, categoryId, supplierId, active);
        return productRepository.findAll(spec, pageable).map(ProductResponse::from);
    }

    /** Full replace of the mutable fields (PUT). SKU uniqueness is re-checked. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, allEntries = true)
    })
    @Transactional
    public ProductResponse replace(Long id, CreateProductRequest request) {
        Product product = getEntity(id);
        String sku = request.sku().trim();
        productRepository.findBySkuIgnoreCase(sku)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new DuplicateResourceException("Product", "sku", sku);
                });
        product.setSku(sku);
        product.setName(request.name().trim());
        product.setDescription(request.description());
        product.setUnitPrice(request.unitPrice());
        product.setReorderLevel(request.reorderLevel());
        product.setCategory(loadCategory(request.categoryId()));
        product.setSupplier(loadSupplierOrNull(request.supplierId()));
        return ProductResponse.from(product);
    }

    /** Partial update (PATCH); only non-null fields are applied. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, allEntries = true)
    })
    @Transactional
    public ProductResponse patch(Long id, UpdateProductRequest request) {
        Product product = getEntity(id);
        if (request.name() != null) {
            product.setName(request.name().trim());
        }
        if (request.description() != null) {
            product.setDescription(request.description());
        }
        if (request.unitPrice() != null) {
            product.setUnitPrice(request.unitPrice());
        }
        if (request.reorderLevel() != null) {
            product.setReorderLevel(request.reorderLevel());
        }
        if (request.categoryId() != null) {
            product.setCategory(loadCategory(request.categoryId()));
        }
        if (request.supplierId() != null) {
            product.setSupplier(loadSupplierOrNull(request.supplierId()));
        }
        if (request.active() != null) {
            product.setActive(request.active());
        }
        return ProductResponse.from(product);
    }

    /** Soft-disables the product so it can no longer be ordered. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.INVENTORY_BY_PRODUCT, allEntries = true)
    })
    @Transactional
    public ProductResponse setActive(Long id, boolean active) {
        Product product = getEntity(id);
        product.setActive(active);
        return ProductResponse.from(product);
    }

    private Category loadCategory(Long categoryId) {
        return categoryRepository.findById(categoryId)
                .orElseThrow(() -> new ResourceNotFoundException("Category", "id", categoryId));
    }

    private Supplier loadSupplierOrNull(Long supplierId) {
        if (supplierId == null) {
            return null;
        }
        return supplierRepository.findById(supplierId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", "id", supplierId));
    }
}
