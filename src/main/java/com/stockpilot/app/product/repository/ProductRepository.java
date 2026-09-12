package com.stockpilot.app.product.repository;

import com.stockpilot.app.product.entity.Product;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository
        extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    @Override
    @EntityGraph(attributePaths = {"category", "supplier"})
    Page<Product> findAll(Specification<Product> spec, Pageable pageable);

    Optional<Product> findBySkuIgnoreCase(String sku);

    boolean existsBySkuIgnoreCase(String sku);

    /**
     * Loads a product with its supplier already initialised. Used by the event
     * consumers, which run on a Kafka listener thread with no open persistence
     * context to lazy-load from.
     */
    @Query("SELECT p FROM Product p LEFT JOIN FETCH p.supplier WHERE p.id = :id")
    Optional<Product> findByIdWithSupplier(@Param("id") Long id);
}
