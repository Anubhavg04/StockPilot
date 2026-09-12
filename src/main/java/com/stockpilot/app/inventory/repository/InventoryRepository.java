package com.stockpilot.app.inventory.repository;

import com.stockpilot.app.inventory.entity.Inventory;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface InventoryRepository extends JpaRepository<Inventory, Long> {

    Optional<Inventory> findByProductIdAndWarehouseId(Long productId, Long warehouseId);

    /** Optional product/warehouse filters, combined. */
    @EntityGraph(attributePaths = {"product", "warehouse"})
    @Query("""
            SELECT i FROM Inventory i
            WHERE (:productId IS NULL OR i.product.id = :productId)
              AND (:warehouseId IS NULL OR i.warehouse.id = :warehouseId)
            """)
    Page<Inventory> search(@Param("productId") Long productId,
                           @Param("warehouseId") Long warehouseId,
                           Pageable pageable);

    /** Rows whose available stock is at or below the product's reorder level. */
    @Query("""
            SELECT i FROM Inventory i
            WHERE i.product.active = true
              AND i.availableQuantity <= i.product.reorderLevel
            """)
    Page<Inventory> findLowStock(Pageable pageable);
}
