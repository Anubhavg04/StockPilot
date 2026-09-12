package com.stockpilot.app.product.dto;

import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.supplier.entity.Supplier;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * Product view model. Category and supplier are flattened to id/name pairs to
 * avoid exposing entities and to keep list payloads compact. Must be built
 * inside an open persistence context (the lazy associations are read here).
 */
public record ProductResponse(
        Long id,
        String sku,
        String name,
        String description,
        BigDecimal unitPrice,
        int reorderLevel,
        boolean active,
        Long categoryId,
        String categoryName,
        Long supplierId,
        String supplierName,
        Instant createdAt,
        Instant updatedAt) {

    public static ProductResponse from(Product product) {
        Supplier supplier = product.getSupplier();
        return new ProductResponse(
                product.getId(),
                product.getSku(),
                product.getName(),
                product.getDescription(),
                product.getUnitPrice(),
                product.getReorderLevel(),
                product.isActive(),
                product.getCategory().getId(),
                product.getCategory().getName(),
                supplier == null ? null : supplier.getId(),
                supplier == null ? null : supplier.getName(),
                product.getCreatedAt(),
                product.getUpdatedAt());
    }
}
