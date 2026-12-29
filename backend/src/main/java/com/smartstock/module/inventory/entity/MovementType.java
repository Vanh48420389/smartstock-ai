package com.smartstock.module.inventory.entity;

/**
 * Immutable ledger entry type recorded in {@code stock_movements}.
 */
public enum MovementType {
    IN_RECEIPT,
    OUT_ISSUE,
    ADJUSTMENT_IN,
    ADJUSTMENT_OUT,
    CANCEL_RECEIPT,
    CANCEL_ISSUE
}
