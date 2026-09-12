package com.stockpilot.app.warehouse.repository;

import com.stockpilot.app.warehouse.entity.Warehouse;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WarehouseRepository extends JpaRepository<Warehouse, Long> {

    Optional<Warehouse> findByCodeIgnoreCase(String code);

    boolean existsByCodeIgnoreCase(String code);

    /** Optional active filter and case-insensitive search over code and name. */
    @Query("""
            SELECT w FROM Warehouse w
            WHERE (:active IS NULL OR w.active = :active)
              AND (:q IS NULL OR LOWER(w.name) LIKE LOWER(CONCAT('%', :q, '%'))
                             OR LOWER(w.code) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<Warehouse> search(@Param("active") Boolean active,
                           @Param("q") String q,
                           Pageable pageable);
}
