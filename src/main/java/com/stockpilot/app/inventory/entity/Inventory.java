package com.stockpilot.app.inventory.entity;

import com.stockpilot.app.common.entity.BaseEntity;
import com.stockpilot.app.product.entity.Product;
import com.stockpilot.app.warehouse.entity.Warehouse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Check;

/**
 * Stock level for one product at one warehouse. There is exactly one row per
 * (product, warehouse) pair. {@code availableQuantity} is free to sell;
 * {@code reservedQuantity} is earmarked for confirmed-but-unshipped orders.
 *
 * <p>The {@code @Version} column enables optimistic locking so concurrent stock
 * mutations cannot silently overwrite each other; the database CHECK constraint
 * is a last line of defence against negative stock.
 */
@Entity
@Table(name = "inventory",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_inventory_product_warehouse", columnNames = {"product_id", "warehouse_id"}),
        indexes = {
                @Index(name = "idx_inventory_product", columnList = "product_id"),
                @Index(name = "idx_inventory_warehouse", columnList = "warehouse_id")
        })
@Check(constraints = "available_quantity >= 0 AND reserved_quantity >= 0")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Inventory extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_inventory_product"))
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "warehouse_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_inventory_warehouse"))
    private Warehouse warehouse;

    @Column(name = "available_quantity", nullable = false)
    @Builder.Default
    private int availableQuantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    @Builder.Default
    private int reservedQuantity = 0;

    @Version
    @Column(nullable = false)
    private long version;

    /** Total physical on-hand (available + reserved). */
    public int getTotalQuantity() {
        return availableQuantity + reservedQuantity;
    }
}
