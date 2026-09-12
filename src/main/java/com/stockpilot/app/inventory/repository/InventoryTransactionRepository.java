package com.stockpilot.app.inventory.repository;

import com.stockpilot.app.inventory.entity.InventoryTransaction;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryTransactionRepository extends JpaRepository<InventoryTransaction, Long> {

    Page<InventoryTransaction> findByInventoryId(Long inventoryId, Pageable pageable);

    Page<InventoryTransaction> findByInventory_Product_Id(Long productId, Pageable pageable);

    Page<InventoryTransaction> findByReferenceTypeAndReferenceId(String referenceType, Long referenceId,
                                                                 Pageable pageable);
}
