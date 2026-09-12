package com.stockpilot.app.inventory.entity;

import com.stockpilot.app.common.entity.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Immutable ledger entry recording a single inventory movement. Each entry
 * snapshots the resulting available/reserved counters plus the signed quantity
 * moved, giving a full, append-only audit trail. Rows are never updated.
 */
@Entity
@Table(name = "inventory_transactions",
        indexes = {
                @Index(name = "idx_inv_txn_inventory", columnList = "inventory_id"),
                @Index(name = "idx_inv_txn_reference", columnList = "reference_type, reference_id"),
                @Index(name = "idx_inv_txn_created", columnList = "created_at")
        })
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryTransaction extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "inventory_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_inv_txn_inventory"))
    private Inventory inventory;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InventoryTransactionType type;

    /** Signed number of units moved by this operation. */
    @Column(name = "quantity_change", nullable = false)
    private int quantityChange;

    @Column(name = "available_after", nullable = false)
    private int availableAfter;

    @Column(name = "reserved_after", nullable = false)
    private int reservedAfter;

    /** Optional source document type, e.g. {@code ORDER}, {@code TRANSFER}, {@code MANUAL}. */
    @Column(name = "reference_type", length = 30)
    private String referenceType;

    @Column(name = "reference_id")
    private Long referenceId;

    @Column(length = 300)
    private String note;

    /** Id of the user who performed the operation (null for system actions). */
    @Column(name = "performed_by_user_id")
    private Long performedByUserId;
}
