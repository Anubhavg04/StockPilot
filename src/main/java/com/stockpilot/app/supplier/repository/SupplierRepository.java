package com.stockpilot.app.supplier.repository;

import com.stockpilot.app.supplier.entity.Supplier;
import com.stockpilot.app.supplier.entity.SupplierStatus;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCase(String name);

    /** Optional status filter and case-insensitive name search, combined. */
    @Query("""
            SELECT s FROM Supplier s
            WHERE (:status IS NULL OR s.status = :status)
              AND (:q IS NULL OR LOWER(s.name) LIKE LOWER(CONCAT('%', :q, '%')))
            """)
    Page<Supplier> search(@Param("status") SupplierStatus status,
                          @Param("q") String q,
                          Pageable pageable);
}
