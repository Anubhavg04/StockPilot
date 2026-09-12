package com.stockpilot.app.inventory.entity;

/**
 * Type of an inventory ledger entry. Each entry snapshots the resulting
 * available/reserved counters, so the type documents which movement occurred.
 */
public enum InventoryTransactionType {

    /** Stock received into a warehouse (available increases). */
    RECEIPT,

    /** Manual correction such as a stock count or damage write-off (available +/-). */
    ADJUSTMENT,

    /** Stock leaving a warehouse in a transfer (available decreases at source). */
    TRANSFER_OUT,

    /** Stock arriving in a warehouse from a transfer (available increases at target). */
    TRANSFER_IN,

    /** Available stock earmarked for a confirmed order (available -> reserved). */
    RESERVATION,

    /** Previously reserved stock returned to the available pool (reserved -> available). */
    RELEASE,

    /** Reserved stock shipped out and removed from on-hand (reserved decreases). */
    ISSUE
}
