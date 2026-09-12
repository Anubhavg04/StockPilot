package com.stockpilot.app.product.repository;

import com.stockpilot.app.product.entity.Product;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.util.StringUtils;

/**
 * Reusable {@link Specification} fragments for filtering products. Null-valued
 * filters return {@code null}, which Spring Data ignores when composing, so the
 * same builder handles any combination of optional query parameters.
 */
public final class ProductSpecifications {

    private ProductSpecifications() {
    }

    public static Specification<Product> active(Boolean active) {
        return (root, query, cb) -> active == null ? null : cb.equal(root.get("active"), active);
    }

    public static Specification<Product> categoryId(Long categoryId) {
        return (root, query, cb) ->
                categoryId == null ? null : cb.equal(root.get("category").get("id"), categoryId);
    }

    public static Specification<Product> supplierId(Long supplierId) {
        return (root, query, cb) ->
                supplierId == null ? null : cb.equal(root.get("supplier").get("id"), supplierId);
    }

    /** Case-insensitive match over SKU and name. */
    public static Specification<Product> search(String term) {
        return (root, query, cb) -> {
            if (!StringUtils.hasText(term)) {
                return null;
            }
            String like = "%" + term.trim().toLowerCase() + "%";
            return cb.or(
                    cb.like(cb.lower(root.get("sku")), like),
                    cb.like(cb.lower(root.get("name")), like));
        };
    }

    public static Specification<Product> build(String search, Long categoryId, Long supplierId, Boolean active) {
        return Specification.where(search(search))
                .and(categoryId(categoryId))
                .and(supplierId(supplierId))
                .and(active(active));
    }
}
