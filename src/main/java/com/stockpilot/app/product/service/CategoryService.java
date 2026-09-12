package com.stockpilot.app.product.service;

import com.stockpilot.app.common.config.CacheConfig;
import com.stockpilot.app.common.exception.DuplicateResourceException;
import com.stockpilot.app.common.exception.ResourceNotFoundException;
import com.stockpilot.app.product.dto.CategoryRequest;
import com.stockpilot.app.product.dto.CategoryResponse;
import com.stockpilot.app.product.entity.Category;
import com.stockpilot.app.product.repository.CategoryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Business logic for product categories.
 *
 * <p>Mutations evict {@link CacheConfig#PRODUCT_BY_ID} in full because
 * {@code ProductResponse} embeds the category name — renaming a category would
 * otherwise leave stale names in cached product payloads.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CategoryService {

    private final CategoryRepository categoryRepository;

    @Transactional
    public Category create(CategoryRequest request) {
        String name = request.name().trim();
        if (categoryRepository.existsByNameIgnoreCase(name)) {
            throw new DuplicateResourceException("Category", "name", name);
        }
        Category category = Category.builder()
                .name(name)
                .description(request.description())
                .active(true)
                .build();
        return categoryRepository.save(category);
    }

    @Transactional(readOnly = true)
    public Category getById(Long id) {
        return categoryRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category", "id", id));
    }

    /**
     * Cached single-category read. The body runs only on a cache miss, so the
     * debug line below doubles as miss instrumentation.
     */
    @Cacheable(cacheNames = CacheConfig.CATEGORY_BY_ID, key = "#id")
    @Transactional(readOnly = true)
    public CategoryResponse getResponse(Long id) {
        log.debug("Cache miss for category {} - loading from database", id);
        return CategoryResponse.from(getById(id));
    }

    @Transactional(readOnly = true)
    public Page<Category> list(Boolean active, Pageable pageable) {
        return active == null
                ? categoryRepository.findAll(pageable)
                : categoryRepository.findByActive(active, pageable);
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CATEGORY_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, allEntries = true)
    })
    @Transactional
    public Category update(Long id, CategoryRequest request) {
        Category category = getById(id);
        String name = request.name().trim();
        categoryRepository.findByNameIgnoreCase(name)
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new DuplicateResourceException("Category", "name", name);
                });
        category.setName(name);
        category.setDescription(request.description());
        return categoryRepository.save(category);
    }

    /** Soft-disables the category; historical products keep their category link. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheConfig.CATEGORY_BY_ID, key = "#id"),
            @CacheEvict(cacheNames = CacheConfig.PRODUCT_BY_ID, allEntries = true)
    })
    @Transactional
    public Category setActive(Long id, boolean active) {
        Category category = getById(id);
        category.setActive(active);
        return categoryRepository.save(category);
    }
}
