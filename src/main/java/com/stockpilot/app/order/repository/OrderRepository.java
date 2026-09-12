package com.stockpilot.app.order.repository;

import com.stockpilot.app.order.entity.Order;
import com.stockpilot.app.order.entity.OrderStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface OrderRepository extends JpaRepository<Order, Long> {

    Optional<Order> findByOrderNumber(String orderNumber);

    boolean existsByOrderNumber(String orderNumber);

    /** Loads an order together with its line items (avoids N+1 on the detail view). */
    @Query("SELECT o FROM Order o LEFT JOIN FETCH o.items WHERE o.id = :id")
    Optional<Order> findByIdWithItems(@Param("id") Long id);

    /** Optional status / warehouse / creator filters plus order-number search. */
    @EntityGraph(attributePaths = {"warehouse"})
    @Query("""
            SELECT o FROM Order o
            WHERE (:status IS NULL OR o.status = :status)
              AND (:warehouseId IS NULL OR o.warehouse.id = :warehouseId)
              AND (:createdBy IS NULL OR o.createdByUserId = :createdBy)
              AND (:q IS NULL OR LOWER(o.orderNumber) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<Order> search(@Param("status") OrderStatus status,
                        @Param("warehouseId") Long warehouseId,
                        @Param("createdBy") Long createdBy,
                        @Param("q") String q,
                        Pageable pageable);
}
